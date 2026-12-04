package com.colna.glassime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import com.colna.glassime.sync.PeerChannel
import com.colna.glassime.sync.SyncClient
import com.colna.glassime.sync.SyncServer
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 跨设备剪贴板：前台服务里跑监听端 + 局域网发现，收到剪贴板就往通了密钥的对端推。
 * 只在设置里手动开启，默认不开。
 */
class SyncService : Service() {

    companion object {
        const val ACTION_START = "com.colna.glassime.action.SYNC_START"
        const val ACTION_STOP = "com.colna.glassime.action.SYNC_STOP"

        private const val CHANNEL_ID = "glassime_sync"
        private const val NOTIFICATION_ID = 41
        private const val SERVICE_TYPE = "_glassime._tcp"

        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        var peerCount: Int = 0
            private set

        @Volatile
        var statusLine: String = "未开启"
            private set
    }

    private lateinit var prefs: Prefs
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var keyPair: KeyPair
    private var server: SyncServer? = null
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var ownServiceName: String = ""

    private val channels = ConcurrentHashMap<String, PeerChannel>()
    private val connecting = HashSet<String>()

    @Volatile
    private var lastRemoteText: String? = null

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        val text = readClipboard() ?: return@OnPrimaryClipChangedListener
        if (text == lastRemoteText) return@OnPrimaryClipChangedListener
        broadcast(text)
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        keyPair = SyncKeyStore.loadOrCreate(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSync()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!running) startSync()
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopSync()
        super.onDestroy()
    }

    private fun startSync() {
        running = true
        statusLine = "正在发现设备…"
        startForeground(NOTIFICATION_ID, buildNotification())
        prefs.syncEnabled = true

        val passphrase = prefs.syncPassphrase
        val deviceName = prefs.deviceName

        server = SyncServer(keyPair, passphrase, deviceName) { channel -> attach(channel) }.also {
            it.start(0)
        }
        clipboardManager.addPrimaryClipChangedListener(clipListener)
        registerNsd()
        startDiscovery()
        updateNotification()
    }

    private fun stopSync() {
        if (!running && server == null) return
        running = false
        peerCount = 0
        statusLine = "未开启"
        try {
            clipboardManager.removePrimaryClipChangedListener(clipListener)
        } catch (_: Throwable) {
            // 忽略
        }
        unregisterNsd()
        channels.values.forEach { it.close() }
        channels.clear()
        server?.close()
        server = null
        prefs.syncEnabled = false
        stopForeground(true)
    }

    private fun attach(channel: PeerChannel) {
        channel.listener = object : PeerChannel.Listener {
            override fun onReady(remoteName: String, fingerprint: String) {
                channels[channel.remoteAddress] = channel
                peerCount = channels.size
                statusLine = "已连接 $remoteName（$fingerprint）"
                updateNotification()
            }

            override fun onClip(text: String) {
                handleRemoteClip(text)
            }

            override fun onClosed(reason: String?) {
                channels.remove(channel.remoteAddress)
                peerCount = channels.size
                if (channels.isEmpty()) statusLine = "正在发现设备…"
                updateNotification()
            }
        }
        channel.start()
    }

    private fun connectTo(host: String, port: Int) {
        val key = "$host:$port"
        synchronized(connecting) {
            if (connecting.contains(key) || channels.containsKey(key)) return
            connecting.add(key)
        }
        Thread {
            try {
                val channel = SyncClient(keyPair, prefs.syncPassphrase, prefs.deviceName)
                    .connect(host, port)
                attach(channel)
            } catch (_: Throwable) {
                // 对端没起来或者已经连上了，忽略
            } finally {
                synchronized(connecting) { connecting.remove(key) }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun handleRemoteClip(text: String) {
        lastRemoteText = text
        ClipboardStore.get(this).add(text)
        if (prefs.syncAutoPaste) {
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("glassime", text))
            } catch (_: Throwable) {
                // 有些系统会限制后台写剪贴板
            }
        }
        statusLine = "刚收到一条剪贴板"
        updateNotification()
    }

    private fun broadcast(text: String) {
        channels.values.forEach { it.sendClip(text) }
    }

    private fun readClipboard(): String? {
        return try {
            val clip = clipboardManager.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(this)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun registerNsd() {
        val nsd = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = nsd
        ownServiceName = "glassime-${UUID.randomUUID().toString().take(8)}"
        val info = NsdServiceInfo().apply {
            serviceName = ownServiceName
            serviceType = SERVICE_TYPE
            port = server?.port ?: 0
            setAttribute("name", prefs.deviceName)
        }
        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                ownServiceName = serviceInfo.serviceName
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        } catch (_: Throwable) {
            // 有些 ROM 不允许注册，退化成手动 IP 连接
        }
    }

    private fun startDiscovery() {
        val nsd = nsdManager ?: return
        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceName == ownServiceName) return
                try {
                    nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit

                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host?.hostAddress ?: return
                            val port = resolved.port
                            if (port <= 0) return
                            connectTo(host, port)
                        }
                    })
                } catch (_: Throwable) {
                    // resolve 启动失败，等下一轮发现
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (_: Throwable) {
            // 发现失败不影响已建立的连接
        }
    }

    private fun unregisterNsd() {
        val nsd = nsdManager
        try {
            discoveryListener?.let { nsd?.stopServiceDiscovery(it) }
        } catch (_: Throwable) {
            // 忽略
        }
        try {
            registrationListener?.let { nsd?.unregisterService(it) }
        } catch (_: Throwable) {
            // 忽略
        }
        discoveryListener = null
        registrationListener = null
        nsdManager = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "跨设备剪贴板",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "同步剪贴板时显示"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, SettingsActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, SyncService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("跨设备剪贴板")
            .setContentText(statusLine)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "关闭", stopIntent).build())
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Throwable) {
            // 没有通知权限就算了，服务照跑
        }
    }
}
