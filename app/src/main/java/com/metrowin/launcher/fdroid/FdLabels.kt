package com.metrowin.launcher.fdroid

import androidx.annotation.StringRes
import com.metrowin.launcher.R

/** The words for what can go wrong with the catalog (F18). */
@StringRes
fun errorRes(kind: FdError): Int = when (kind) {
    FdError.Offline -> R.string.fd_err_offline
    FdError.Dns -> R.string.fd_err_dns
    FdError.Certificate -> R.string.fd_err_certificate
    FdError.Slow -> R.string.fd_err_slow
    FdError.Http -> R.string.fd_err_http
    FdError.Corrupt -> R.string.fd_err_corrupt
    FdError.Signature -> R.string.fd_err_signature
    FdError.Fingerprint -> R.string.fd_err_fingerprint
    FdError.Format -> R.string.fd_err_format
    FdError.Disk -> R.string.fd_err_disk
    FdError.Blocked -> R.string.fd_err_blocked
    FdError.Rollback -> R.string.fd_err_rollback
    FdError.Future -> R.string.fd_err_future
    else -> R.string.fd_err_other
}

/** The error a repository kept ("Dns", "Http:503") as a kind and its detail. */
fun parseError(text: String): Pair<FdError, String> {
    if (text.isEmpty()) return FdError.None to ""
    val kind = FdError.entries.firstOrNull { it.name == text.substringBefore(':') } ?: FdError.Other
    return kind to text.substringAfter(':', "")
}
