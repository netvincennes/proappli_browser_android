package com.proappli.browser.data

/** Soutien au projet : liens de paiement publics (les mêmes que sur ordinateur) et moment de la demande. */
object Support {
    const val CARD_URL = "https://buy.stripe.com/bJecN5dOv6xK442a7f9sk04"
    const val PORTAL_URL = "https://billing.stripe.com/p/login/cNi6oHbGn9JW7ge93b9sk00"
    val MONTHLY = listOf(
        3 to "https://buy.stripe.com/aFacN539Re0c8ki3IR9sk05",
        5 to "https://buy.stripe.com/9B68wPbGn09mfMKgvD9sk06",
        10 to "https://buy.stripe.com/5kQbJ1cKr5tGfMKgvD9sk07",
    )

    private const val DAY = 86_400L
    const val FIRST = 3 * DAY
    const val LATER = 30 * DAY
    const val DONE = 365 * DAY

    /** [next] = 0 : la date n'est pas encore fixée, on ne demande rien. */
    fun isDue(next: Long, now: Long, isPrivate: Boolean): Boolean = !isPrivate && next > 0 && now >= next
}
