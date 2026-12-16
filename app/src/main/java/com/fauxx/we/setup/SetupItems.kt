package com.fauxx.we.setup

/**
 * The Setup hub's checklist: tools that work alongside this app. Items with [packageName] tick
 * themselves when the app is installed; the rest the member ticks by hand.
 */
data class SetupItem(
    val id: String,
    val title: String,
    val detail: String,
    /** Installed app that completes this item, if any of these is found. */
    val packageNames: List<String> = emptyList(),
    /** Where to get it or check it. */
    val link: String? = null,
    val linkLabel: String? = null,
)

object SetupItems {
    val ALL: List<SetupItem> = listOf(
        SetupItem(
            id = "browser",
            title = "A browser that sends Global Privacy Control",
            detail = "Brave sends it out of the box. In Firefox or IronFox, turn on \"Tell websites not to sell or share my data\" in Settings > Privacy.",
            packageNames = listOf("com.brave.browser", "org.mozilla.firefox", "org.ironfoxoss.ironfox"),
            link = "https://f-droid.org/packages/org.ironfoxoss.ironfox/",
            linkLabel = "IronFox on F-Droid",
        ),
        SetupItem(
            id = "gpc_check",
            title = "Global Privacy Control is on",
            detail = "Open the test page in the browser you use. It should say GPC is detected.",
            link = "https://globalprivacycontrol.org/",
            linkLabel = "Test page",
        ),
        SetupItem(
            id = "adnauseam",
            title = "AdNauseam in Firefox or IronFox",
            detail = "Blocks ads and quietly clicks them in the background, so ad profiles fill with noise.",
            link = "https://addons.mozilla.org/firefox/addon/adnauseam/",
            linkLabel = "Add-on page",
        ),
        SetupItem(
            id = "canvasblocker",
            title = "CanvasBlocker or JShelter",
            detail = "Changes the fingerprint sites read from your browser, so visits are harder to link.",
            link = "https://addons.mozilla.org/firefox/addon/canvasblocker/",
            linkLabel = "Add-on page",
        ),
        SetupItem(
            id = "shelter",
            title = "Shelter for apps you don't trust",
            detail = "Puts nosy apps in a work profile, cut off from your contacts, files and other apps.",
            packageNames = listOf("net.typeblog.shelter"),
            link = "https://f-droid.org/packages/net.typeblog.shelter/",
            linkLabel = "Shelter on F-Droid",
        ),
        SetupItem(
            id = "ad_id",
            title = "Advertising ID deleted",
            detail = "Settings > Google > All services > Ads > Delete advertising ID.",
        ),
        SetupItem(
            id = "ad_profiles",
            title = "Ad profile exports for the scoreboard",
            detail = "Download your Google and Facebook ad interests now, then again in a few weeks, and import both on the Targeting tab.",
            link = "https://takeout.google.com/",
            linkLabel = "Google Takeout",
        ),
    )
}
