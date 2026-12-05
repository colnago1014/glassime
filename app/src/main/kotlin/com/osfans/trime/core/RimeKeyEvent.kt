/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * 节选自 Trime 的 core 包，只保留本输入法用得到的最小 JNI 面。
 */

package com.osfans.trime.core

data class SchemaItem(
    val schemaId: String,
    val schemaName: String,
)

/** 只保留按键码查询，键盘输入走 processRimeKey。 */
data class RimeKeyEvent(
    val value: Int,
    val modifiers: Int,
    val repr: String,
) {
    override fun toString() = repr

    companion object {
        @JvmStatic
        external fun getKeycodeByName(name: String): Int

        @JvmStatic
        external fun getModifierByName(name: String): Int
    }
}
