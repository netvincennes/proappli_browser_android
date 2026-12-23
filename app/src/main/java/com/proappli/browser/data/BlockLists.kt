package com.proappli.browser.data

data class BlockListDef(
    val id: String,
    val title: String,
    val description: String,
    val url: String?,
    val builtin: Boolean,
)

data class BlockListInfo(
    val id: String,
    val title: String,
    val description: String,
    val url: String?,
    val builtin: Boolean,
    val enabled: Boolean,
    val count: Int,
    val updated: String?,
)

/** Catalogue des listes : noyaux intégrés + listes hosts téléchargeables (mises à jour à la demande). */
val BLOCKLIST_CATALOG: List<BlockListDef> = listOf(
    BlockListDef(
        "ads-trackers", "Publicités et traqueurs",
        "Liste intégrée de base (mêmes domaines que le bureau).", null, true,
    ),
    BlockListDef(
        "phishing-local", "Hameçonnage local",
        "Liste intégrée vide, à compléter avec vos propres domaines.", null, true,
    ),
    BlockListDef(
        "stevenblack-ads", "StevenBlack (publicités + malwares)",
        "Liste hosts mise à jour depuis GitHub (raw.githubusercontent.com).",
        "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", false,
    ),
    BlockListDef(
        "adaway-ads", "AdAway (publicités)",
        "Liste hosts AdAway (adaway.org).",
        "https://adaway.org/hosts.txt", false,
    ),
    BlockListDef(
        "phishing-army", "Phishing Army (hameçonnage)",
        "Liste hosts d'hameçonnage Phishing Army.",
        "https://phishing.army/download/phishing_army_blocklist_extended.txt", false,
    ),
)
