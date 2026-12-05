/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * 复制自 Trime（同文输入法）v3.3.13 的 RimeProto.kt。
 * 这些类是 librime_jni.so 通过 JNI 构造返回值的契约，
 * 类名、构造参数顺序必须和原生层一致，否则会 NoSuchMethodError。
 */

package com.osfans.trime.core

data class CommitProto(
    val text: String?,
)

data class CandidateProto(
    val text: String,
    val comment: String,
    val label: String,
)

data class CompositionProto(
    val length: Int = 0,
    val cursorPos: Int = 0,
    val selStart: Int = 0,
    val selEnd: Int = 0,
    val preedit: String? = null,
    val commitTextPreview: String? = null,
) {
    internal constructor(text: String) : this(
        text.length,
        text.length,
        text.length,
        text.length,
        text,
    )
}

data class ContextProto(
    val composition: CompositionProto = CompositionProto(),
    val input: String = "",
    val caretPos: Int = 0,
)

data class StatusProto(
    val schemaId: String = "",
    val schemaName: String = "",
    val isDisabled: Boolean = true,
    val isComposing: Boolean = false,
    val isAsciiMode: Boolean = true,
    val isFullShape: Boolean = false,
    val isSimplified: Boolean = false,
    val isTraditional: Boolean = false,
    val isAsciiPunct: Boolean = true,
)

sealed interface Candidates {
    val candidates: Array<CandidateProto>
    val highlighted: Int

    data class Paged(
        val hasPrevPage: Boolean = false,
        val hasNextPage: Boolean = false,
        val isHorizontalLayout: Boolean = false,
        override val highlighted: Int = 0,
        override val candidates: Array<CandidateProto> = arrayOf(),
    ) : Candidates

    data class Bulk(
        val total: Int = -1,
        override val highlighted: Int = 0,
        override val candidates: Array<CandidateProto> = arrayOf(),
    ) : Candidates
}

data class RimeResponse(
    val commit: CommitProto,
    val composition: CompositionProto,
    val candidates: Candidates,
    val status: StatusProto,
)
