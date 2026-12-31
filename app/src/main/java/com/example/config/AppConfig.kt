package com.example.config

enum class AuthMode {
    GOOGLE_ONLY,
    EMAIL_ONLY,
    BOTH
}

object AppConfig {
    val DEFAULT_AUTH_MODE: AuthMode = AuthMode.GOOGLE_ONLY
    const val APP_NAME = "PR-Fams Pro"
    const val TARGET_URL = "https://pr.social/?ref=c5c6d50d"
    const val TASKS_URL = "https://pr.social/tasks"
    const val FAMSUP_URL = "https://famsuptasks.com?ref=459229"
    const val INSTAGRAM_LOGIN_URL = "https://www.instagram.com/accounts/login/"
    const val TWITTER_LOGIN_URL = "https://x.com/i/flow/login"
    const val TELEGRAM_TRIAL_URL = "https://t.me/autoearn25"
    const val TELEGRAM_GROUP_URL = "https://t.me/autoearn25"
    const val DEVELOPER_WHATSAPP_URL = "https://wa.me/8801586121973"
    const val DEVELOPER_TELEGRAM_URL = "https://t.me/tasinjami"
    const val SETUP_GUIDE_URL = "https://t.me/autoearn25"

    const val NAGAD_NUMBER = "01905424467"
    const val BKASH_NUMBER = "01586121973"
    const val BINANCE_PAY_ID = "919132377"

    const val BDT_PER_USD = 125.0
    const val DEFAULT_MIN_DEPOSIT_BDT = 20.0
    const val DEFAULT_MIN_WITHDRAW_BDT = 50.0
    const val DEFAULT_REFERRAL_REWARD_BDT = 15.0
    const val DEFAULT_REFERRAL_COMMISSION_PERCENT = 20.0
    const val TRIAL_DURATION_MS = 4L * 60L * 60L * 1000L
    const val TRIAL_MIN_RETURN_MS = 1000L
    const val MAX_SCREENSHOT_BYTES = 145 * 1024

    const val DEFAULT_ANTIBAN_DELAY_SEC = 4
    const val TASK_WATCHDOG_MS = 45_000L
    const val EMPTY_TASK_RELOAD_DELAY_MS = 45_000L

    val HOUR_OPTIONS = listOf(1, 2, 4, 8, 12, 24, -1) // -1 = Non-Stop
}
