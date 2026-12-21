package com.leon.be_nobat.domain.model

import com.leon.be_nobat.data.remote.BeNobatApiException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import java.net.UnknownHostException

/**
 * Identifier accepted by the customer login form. The new .NET backend
 * `/auth/login` endpoint expects an email address; if the user types a
 * mobile number we surface a clear validation error so they can correct it.
 *
 * The parser is kept around for the register flow (where `phoneNumber` is a
 * separate field) and for future migrations.
 */
sealed interface LoginIdentifier {
    val value: String

    data class Email(override val value: String) : LoginIdentifier
    data class Mobile(override val value: String) : LoginIdentifier

    companion object {
        private val emailPattern = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", RegexOption.IGNORE_CASE)
        private val iranianMobilePattern = Regex("^(?:\\+98|0098|98|0)?9\\d{9}$")

        private fun toLatinDigit(ch: Char): Char = when (ch) {
            in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
            in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
            else -> ch
        }

        fun normalizeIranianMobileDigits(value: String): String =
            value.map(::toLatinDigit).joinToString("")
                .replace(Regex("[\\s\\-()\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
                .trim()

        fun parse(rawValue: String): Result<LoginIdentifier> {
            val normalized = rawValue.trim()
            val cleanDigits = normalizeIranianMobileDigits(normalized)
            return when {
                emailPattern.matches(normalized) -> Result.success(Email(normalized.lowercase()))
                iranianMobilePattern.matches(cleanDigits) -> Result.success(
                    Mobile(normalizeIranianMobileForRegister(cleanDigits))
                )
                else -> Result.failure(AuthException.InvalidIdentifier)
            }
        }

        fun isIranianMobile(value: String): Boolean = iranianMobilePattern.matches(normalizeIranianMobileDigits(value))
        fun isValidEmail(value: String): Boolean = emailPattern.matches(value.trim())

        /** Iranian mobile canonical form: `+989XXXXXXXXX`. */
        fun normalizeIranianMobile(value: String): String {
            val clean = normalizeIranianMobileDigits(value)
            val nationalNumber = when {
                clean.startsWith("0098") -> clean.removePrefix("0098")
                clean.startsWith("+98") -> clean.removePrefix("+98")
                clean.startsWith("98") -> clean.removePrefix("98")
                clean.startsWith("0") -> clean.removePrefix("0")
                else -> clean
            }
            return "+98$nationalNumber"
        }

        /** Iranian mobile as required by `/auth/register`: `09XXXXXXXXX`. */
        fun normalizeIranianMobileForRegister(value: String): String {
            val clean = normalizeIranianMobileDigits(value)
            val national = when {
                clean.startsWith("0098") -> clean.removePrefix("0098")
                clean.startsWith("+98") -> clean.removePrefix("+98")
                clean.startsWith("98") -> clean.removePrefix("98")
                clean.startsWith("0") -> clean.removePrefix("0")
                else -> clean
            }
            return "0$national"
        }
    }
}

/**
 * Domain-level auth/account errors. The `fromApi` companion maps
 * [BeNobatApiException] (HTTP-level) into one of these typed errors so the
 * UI can show a localized message per case.
 */
@Suppress("ExceptionShouldNotBeAnObject")
sealed class AuthException : Exception() {
    override fun fillInStackTrace(): Throwable = this

    data object InvalidIdentifier : AuthException()
    data object InvalidDisplayName : AuthException()
    data object InvalidPhone : AuthException()
    data object InvalidEmail : AuthException()
    data class InvalidInput(override val message: String) : AuthException()
    data object EmptyPassword : AuthException()
    data object WeakPassword : AuthException()
    data object InvalidCredentials : AuthException()
    data object AccountLocked : AuthException()
    data object DuplicateEmail : AuthException()
    data object DuplicatePhone : AuthException()
    data object PasswordMismatch : AuthException()
    data object Unauthorized : AuthException()
    data object Forbidden : AuthException()
    data object NotFound : AuthException()
    data object Conflict : AuthException()
    data object TooManyRequests : AuthException()
    data object ServiceUnavailable : AuthException()
    data object NetworkUnavailable : AuthException()
    data object RequestTimedOut : AuthException()
    data object Unexpected : AuthException()

    companion object {
        /**
         * Map a [BeNobatApiException] (or any Throwable) into a typed
         * [AuthException]. Falls back to [Unexpected] for unknown errors.
         */
        fun fromApi(throwable: Throwable): AuthException = when (throwable) {
            is AuthException -> throwable
            is HttpRequestTimeoutException, is SocketTimeoutException, is ConnectTimeoutException -> RequestTimedOut
            is UnknownHostException, is IOException -> NetworkUnavailable
            is BeNobatApiException -> {
                when (throwable.statusCode) {
                    401 -> when (throwable.code) {
                        "account_locked" -> AccountLocked
                        else -> InvalidCredentials
                    }
                    403 -> Forbidden
                    404 -> NotFound
                    409 -> when (throwable.code) {
                        "duplicate_email" -> DuplicateEmail
                        "duplicate_phone" -> DuplicatePhone
                        "password_mismatch" -> PasswordMismatch
                        "review_exists" -> Conflict
                        else -> Conflict
                    }
                    429 -> TooManyRequests
                    in 500..599 -> ServiceUnavailable
                    else -> when (throwable.code) {
                        "invalid_credentials" -> InvalidCredentials
                        "account_locked" -> AccountLocked
                        "duplicate_email" -> DuplicateEmail
                        "duplicate_phone" -> DuplicatePhone
                        "password_mismatch" -> PasswordMismatch
                        "weak_password" -> WeakPassword
                        "rate_limited" -> TooManyRequests
                        "unauthorized" -> Unauthorized
                        "forbidden" -> Forbidden
                        "not_found" -> NotFound
                        "invalid_invite_code" -> InvalidInput(throwable.message?.takeIf { it.isNotBlank() } ?: "کد دعوت شعبه معتبر نمی‌باشد.")
                        "invalid_input" -> if (!throwable.message.isNullOrBlank()) InvalidInput(throwable.message) else InvalidIdentifier
                        else -> Unexpected
                    }
                }
            }
            else -> Unexpected
        }
    }
}
