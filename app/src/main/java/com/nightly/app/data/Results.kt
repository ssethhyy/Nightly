package com.nightly.app.data

import io.github.jan.supabase.auth.exception.TokenExpiredException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Like [runCatching], but lets coroutine cancellation through. */
suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/** SQLSTATE codes the backend raises with a message meant for people. */
private val FRIENDLY_CODES = setOf("P0002", "22023", "23505", "28000", "42501", "54000")

fun Throwable.userMessage(): String = when (this) {
    is GarminException -> message.orEmpty()
    is PostgrestRestException -> if (code in FRIENDLY_CODES) error else "Something went wrong on the server. Try again."
    is HttpRequestException, is IOException, is TokenExpiredException -> "You seem to be offline. Check your connection and try again."
    else -> "Something went wrong. Try again."
}
