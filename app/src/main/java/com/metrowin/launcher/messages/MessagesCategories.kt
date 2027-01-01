package com.metrowin.launcher.messages

/** The local sort of the list into promotions and banks: only a sender that is not a contact and is a company (letters or a short code), by the words of its last text. Nothing leaves the phone. */
internal object MessagesCategories {
    enum class Kind { Promo, Bank }

    private val BANK = Regex(
        "\\b(?:bank\\w*|banca|banco|banque|iban|bonifico|addebit\\w*|accredit\\w*|saldo|balance|transaz\\w*|transaction\\w*|bancomat|postepay|" +
            "kontostand|[uü]berweisung|abbuchung|virement|compte|cuenta|transferencia|d[eé]bito|cr[eé]dito|carta|card|karte|tarjeta|cart[aã]o|conto|konto|conta)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val PROMO = Regex(
        "offert\\w*|sconto|sconti|\\bsaldi\\b|promo\\w*|gratis|gratuit\\w*|\\bfree\\b|\\bsale\\b|discount|coupon|voucher|unsubscribe|disiscri\\w*|\\bstop\\b|cashback|" +
            "oferta|descuento|rabatt|angebot|gutschein|soldes|r[eé]duction|remise|desconto|promo[cç]\\w*|\\d\\s?%",
        RegexOption.IGNORE_CASE,
    )

    /** A company writes with letters or a short code, never with a long number. */
    fun isCompany(address: String): Boolean = address.any(Char::isLetter) || address.count(Char::isDigit).let { it in 1..6 && '+' !in address }

    /** The kind of a conversation with [address] whose last text is [text], or null (a contact, a person, or nothing recognised). The bank wins over the promotion. */
    fun of(address: String, text: String, isContact: Boolean): Kind? = when {
        isContact || ',' in address || !isCompany(address) -> null
        BANK.containsMatchIn(text) -> Kind.Bank
        PROMO.containsMatchIn(text) -> Kind.Promo
        else -> null
    }
}
