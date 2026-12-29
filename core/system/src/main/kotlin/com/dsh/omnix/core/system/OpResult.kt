package com.dsh.omnix.core.system

import kotlinx.serialization.Serializable

@Serializable
enum class ErrorCode {
    OK,
    NO_ROOT,
    NO_PERM,
    ROM_BLOCKED,
    NOT_FOUND,
    TIMEOUT,
    UNSUPPORTED,
    INVALID,
    CONFLICT,
    IO_ERROR
}

@Serializable
data class OpResult<T>(
    val ok: Boolean,
    val code: ErrorCode = if (ok) ErrorCode.OK else ErrorCode.IO_ERROR,
    val message: String = "",
    val detail: String = "",
    val data: T? = null
) {
    companion object {
        fun <T> success(data: T? = null, message: String = "操作成功", detail: String = ""): OpResult<T> =
            OpResult(ok = true, code = ErrorCode.OK, message = message, detail = detail, data = data)

        fun <T> error(
            code: ErrorCode,
            message: String,
            detail: String = "",
            data: T? = null
        ): OpResult<T> = OpResult(ok = false, code = code, message = message, detail = detail, data = data)
    }
}
