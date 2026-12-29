package com.sanatanai.main.ui

import com.sanatanai.main.data.ApiException
import com.sanatanai.main.data.NetworkException

/** A short message for the person, kept as a type so it can be shown in either language. */
sealed interface Notice {
    data object Offline : Notice
    data object RateLimited : Notice
    data object Generic : Notice
    data object LoadChats : Notice
    data object ChatNotFound : Notice
    data object ChatExported : Notice
    data object NothingToExport : Notice
    data object ExportFailed : Notice
    data object ChatImported : Notice
    data object InvalidChatFile : Notice
    data object ChatFileTooLarge : Notice
    data object ImportFailed : Notice
    data object FileLimit : Notice
    data object FileUnsupported : Notice
    data object EnhanceEmpty : Notice
    data object EnhanceFailed : Notice
    data object VoiceUnavailable : Notice
    data object ReadAloudUnavailable : Notice
    data object CameraUnavailable : Notice
    data object InvalidEmail : Notice
    data object InvalidOtp : Notice
    data object WrongOtp : Notice
    data object ExpiredOtp : Notice
    data object GoogleMismatch : Notice
    data object GoogleFailed : Notice
    data object SignInFailed : Notice
    data object Saved : Notice
    data object MemoryDeleted : Notice

    /** A message written by the server (already safe to show). */
    data class Server(val message: String) : Notice
}

fun Throwable.toNotice(): Notice = when (this) {
    is NetworkException -> Notice.Offline
    is ApiException -> when {
        status == 429 -> Notice.RateLimited
        message.isNotBlank() -> Notice.Server(message)
        else -> Notice.Generic
    }
    else -> Notice.Generic
}

/** For the proof asked before a destructive action. */
fun Throwable.toVerificationNotice(): Notice = when {
    this is ApiException && code == "otp_invalid" -> Notice.WrongOtp
    this is ApiException && code == "otp_expired" -> Notice.ExpiredOtp
    this is ApiException && code == "google_mismatch" -> Notice.GoogleMismatch
    this is ApiException && (code == "google_invalid" || code == "google_expired") -> Notice.GoogleFailed
    // The server says whether a code is already on its way or the email is locked.
    this is ApiException && status == 429 -> Notice.Server(message)
    else -> toNotice()
}

fun Notice.text(strings: Strings): String = when (this) {
    Notice.Offline -> strings.errorOffline
    Notice.RateLimited -> strings.errorRateLimited
    Notice.Generic -> strings.errorGeneric
    Notice.LoadChats -> strings.errorLoadChats
    Notice.ChatNotFound -> strings.errorChatNotFound
    Notice.ChatExported -> strings.chatExported
    Notice.NothingToExport -> strings.nothingToExport
    Notice.ExportFailed -> strings.exportFailed
    Notice.ChatImported -> strings.chatImported
    Notice.InvalidChatFile -> strings.invalidChatFile
    Notice.ChatFileTooLarge -> strings.chatFileTooLarge
    Notice.ImportFailed -> strings.importFailed
    Notice.FileLimit -> strings.fileLimit
    Notice.FileUnsupported -> strings.fileUnsupported
    Notice.EnhanceEmpty -> strings.enhanceEmpty
    Notice.EnhanceFailed -> strings.enhanceFailed
    Notice.VoiceUnavailable -> strings.voiceUnavailable
    Notice.ReadAloudUnavailable -> strings.readAloudUnavailable
    Notice.CameraUnavailable -> strings.cameraUnavailable
    Notice.InvalidEmail -> strings.errorInvalidEmail
    Notice.InvalidOtp -> strings.errorInvalidOtp
    Notice.WrongOtp -> strings.errorWrongOtp
    Notice.ExpiredOtp -> strings.errorExpiredOtp
    Notice.GoogleMismatch -> strings.errorGoogleMismatch
    Notice.GoogleFailed -> strings.errorGoogleFailed
    Notice.SignInFailed -> strings.errorSignIn
    Notice.Saved -> strings.saved
    Notice.MemoryDeleted -> strings.memoryDeleted
    is Notice.Server -> message
}
