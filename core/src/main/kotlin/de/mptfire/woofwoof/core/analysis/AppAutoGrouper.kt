package de.mptfire.woofwoof.core.analysis

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import de.mptfire.woofwoof.core.db.AppSnapshotEntity

/**
 * 100% offline deterministic app auto-grouper.
 * Combines Android ApplicationInfo.category (API 26-31+), legacy FLAG_IS_GAME,
 * and broad clean-room domain/package/label heuristics across 11 practical groups:
 *   Privacy, Finance, Social, Work, Media, Travel, Shopping, Health, Sports, Games, Tools.
 * Never touches apps already manually grouped by the user.
 */
object AppAutoGrouper {

    const val AUTO_GROUP_VERSION = 3

    fun classify(context: Context, apps: List<AppSnapshotEntity>): Map<String, String> {
        val pm = context.packageManager
        val out = LinkedHashMap<String, String>(apps.size)
        for (app in apps) {
            val ai = runCatching { pm.getApplicationInfo(app.packageName, 0) }.getOrNull()
            val cat = ai?.category ?: -1
            @Suppress("DEPRECATION")
            val isLegacyGame = ai != null && (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            val group = classifyOne(app.packageName, app.label, cat, isLegacyGame)
            if (group != null) {
                out[app.packageName] = group
            }
        }
        return out
    }

    /** Pure-JVM testable classifier. */
    fun classifyOne(
        packageName: String,
        label: String,
        osCategory: Int,
        isLegacyGame: Boolean = false,
    ): String? {
        val pkg = packageName.lowercase()
        val lbl = label.lowercase()
        val hay = "$pkg $lbl"

        // 1. High-precision Security/Privacy & Finance checks run first because Android
        // often leaves wallets, authenticators, VPNs, and FOSS stores as UNDEFINED or Tools.
        if (matchesAny(hay, PRIVACY_KEYWORDS)) return "Privacy"
        if (matchesAny(hay, FINANCE_KEYWORDS)) return "Finance"

        // 2. Native Android OS category (API 26+, ACCESSIBILITY on API 31+) & legacy FLAG_IS_GAME
        if (isLegacyGame) return "Games"
        val fromOs = when {
            osCategory == ApplicationInfo.CATEGORY_GAME -> "Games"
            osCategory == ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            osCategory == ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Work"
            osCategory == ApplicationInfo.CATEGORY_AUDIO ||
                osCategory == ApplicationInfo.CATEGORY_VIDEO ||
                osCategory == ApplicationInfo.CATEGORY_IMAGE -> "Media"
            osCategory == ApplicationInfo.CATEGORY_MAPS -> "Travel"
            osCategory == ApplicationInfo.CATEGORY_NEWS -> "Tools"
            Build.VERSION.SDK_INT >= 31 && osCategory == ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Tools"
            else -> null
        }
        if (fromOs != null) return fromOs

        // 3. Broad domain heuristics for CATEGORY_UNDEFINED apps
        return when {
            matchesAny(hay, GAMES_KEYWORDS) -> "Games"
            matchesAny(hay, SPORTS_KEYWORDS) -> "Sports"
            matchesAny(hay, SOCIAL_KEYWORDS) -> "Social"
            matchesAny(hay, TRAVEL_KEYWORDS) -> "Travel"
            matchesAny(hay, SHOPPING_KEYWORDS) -> "Shopping"
            matchesAny(hay, HEALTH_KEYWORDS) -> "Health"
            matchesAny(hay, WORK_KEYWORDS) -> "Work"
            matchesAny(hay, MEDIA_KEYWORDS) -> "Media"
            matchesAny(hay, TOOLS_KEYWORDS) -> "Tools"
            else -> null
        }
    }

    private fun matchesAny(hay: String, keywords: List<String>): Boolean =
        keywords.any { hay.contains(it) }

    private val PRIVACY_KEYWORDS = listOf(
        "vpn", "orbot", "torbrowser", "torproject", "firewall", "netguard", "wireguard",
        "mullvad", "proton", "keepass", "bitwarden", "vault", "aegis", "2fa", "totp",
        "authenticator", "org.fdroid", "f-droid", "droidify", "obtainium", "woofwoof",
        "openkeychain", "privacy", "pgp", "gpg", "dns", "adaway", "rethink", "shelter",
        "insular", "graphene", "calyx", "ivpn", "tailscale", "zerotier", "shizuku",
        "magisk", "kernelsu", "amber", "signer", "keyguard", "passbolt", "ente.auth",
        "cryptomator", "veracrypt", "exif", "scramble", "trackercontrol", "citrine",
    )

    private val FINANCE_KEYWORDS = listOf(
        "bank", "wallet", "bitcoin", "btc", "lightning", "zeus", "phoenix", "mutiny",
        "trezor", "ledger", "bitbox", "coldcard", "bluewallet", "nunchuk", "breez",
        "aqua", "alby", "cashu", "ecash", "minibits", "monero", "cakewallet", "electrum",
        "sparrow", "finance", "trade", "broker", "invest", "stock", "tax", "budget",
        "expense", "invoice", "accounting", "wise", "revolut", "paypal", "stripe",
        "n26", "sparkasse", "dkb", "comdirect", "consors", "scalable", "klarna",
        "bunq", "monzo", "starling", "coinbase", "kraken", "binance", "bisq", "robosats",
        "peachbitcoin", "relai", "strike", "payback", "walletconnect", "pump.fun",
    )

    private val SOCIAL_KEYWORDS = listOf(
        "social.", "chat", "messag", "signal", "matrix", "element", "telegram", "whatsapp",
        "nostr", "primal", "damus", "yakihonne", "snort", "coracle", "ditto", "noornote",
        "pearnote", "grimoire", "tbone", "wisp", "firewisp", "mastodon", "fediverse",
        "tusky", "bluesky", "bsky", "discord", "reddit", "lemmy", "forum", "dialer",
        "contacts", "threema", "session", "simplex", "briar", "molly", "conversations",
        "xabber", "xmpp", "deltachat", "viber", "skype", "instagram", "facebook",
        "linkedin", "twitter", "threads", "snapchat", "tiktok", "twitch", "irc",
        "freenode", "libera",
    )

    private val SPORTS_KEYWORDS = listOf(
        "golf", "caddie", "hole19", "albatros", "tennis", "football", "soccer",
        "basketball", "baseball", "cricket", "rugby", "ski", "snowboard", "surf",
        "swim", "sport", "openlift", "strava", "komoot", "alltrails",
    )

    private val WORK_KEYWORDS = listOf(
        "mail", "email", "gmail", "outlook", "calendar", "office", "docs", "sheets",
        "slides", "notes", "markdown", "obsidian", "joplin", "logseq", "notion",
        "termux", "ssh", "juicessh", "connectbot", "git", "github", "gitlab", "gitea",
        "forgejo", "code", "editor", "pdf", "todo", "task", "trello", "jira", "linear",
        "slack", "teams", "zoom", "meet", "jitsi", "nextcloud", "owncloud", "syncthing",
        "libreoffice", "collabora", "thunderbird", "k9", "fairemail", "tuta", "fastmail",
        "claude", "chatgpt", "openai", "ollama", "pocketpal", "perplexity", "gemini",
        "copilot", "work", "hr", "timesheet", "scanner", "ocr", "print",
    )

    private val MEDIA_KEYWORDS = listOf(
        "music", "podcast", "podtunes", "tunes", "radio", "audio", "video", "player",
        "vlc", "mpv", "kodi", "gallery", "photo", "camera", "opencamera", "gcam",
        "newpipe", "pipepipe", "tubular", "grayjay", "libretube", "youtube", "ytdl",
        "revanced", "spotify", "tidal", "bandcamp", "soundcloud", "jellyfin", "plex",
        "emby", "subsonic", "symfonium", "antennapod", "audiobook", "voice", "recorder",
        "ebook", "koreader", "kindle", "calibre", "comic", "manga", "mihon", "tachiyomi",
        "netflix", "disney", "primevideo", "cinema", "tv", "iptv", "stream", "capcut",
        "snapseed", "lightroom", "gimp",
    )

    private val TRAVEL_KEYWORDS = listOf(
        "maps", "osmand", "organicmaps", "comaps", "magic.earth", "waze", "navigation",
        "navigator", "hafas", "gps", "gpx", "transit", "bahn", "train", "rail", "bus",
        "metro", "subway", "flight", "airline", "lufthansa", "ryanair", "easyjet",
        "booking", "airbnb", "hotel", "hostel", "uber", "bolt", "freenow", "taxi",
        "lyft", "lime", "tier", "voi", "park", "easypark", "parkster", "paybyphone",
        "charge", "evmap", "abrp", "adac", "pannenhilfe", "breakdown", "hiking", "bike",
        "scooter", "car", "auto", "fuel", "tank", "blablacar", "flixbus", "rome2rio",
        "tripadvisor",
    )

    private val SHOPPING_KEYWORDS = listOf(
        "shop", "store", "buy", "joybuy", "amazon", "ebay", "kleinanzeigen", "etsy",
        "aliexpress", "ikea", "zalando", "otto", "lidl", "aldi", "rewe", "edeka",
        "kaufland", "dm.", "rossmann", "mediamarkt", "saturn", "decathlon", "deliver",
        "lieferando", "wolt", "ubereats", "doordash", "food", "pizza", "kfc", "mcdonald",
        "burger", "cafe", "coffee", "restaurant", "dhl", "dpd", "hermes", "ups", "fedex",
        "post", "parcel", "package", "track", "coupon", "deal", "mydealz", "idealo",
        "geizhals", "vinted", "willhaben", "markt", "grocery", "supermarket",
    )

    private val HEALTH_KEYWORDS = listOf(
        "health", "fit", "workout", "gym", "run", "cycle", "step", "pedometer",
        "garmin", "polar", "suunto", "whoop", "oura", "gadgetbridge", "meditat",
        "sleep", "calorie", "nutrition", "fasting", "water", "habit", "medical",
        "doctor", "doc", "doctolib", "pharmacy", "apotheke", "patient", "clinic",
        "hospital", "heart", "blood", "glucose", "dental", "insurance", "krankenkasse",
        "tk.", "aok", "barmer", "yoga", "stretch", "weight", "bmi", "cycletrack",
    )

    private val GAMES_KEYWORDS = listOf(
        "game", "chess", "lichess", "sudoku", "puzzle", "solitaire", "tetris", "snake",
        "roguelike", "survivor", "brotato", "minecraft", "roblox", "steam", "epicgames",
        "nintendo", "gigapocalypse", "piplosion", "retroarch", "ppsspp", "dolphin",
        "citra", "yuzu", "duckstation", "aether", "emulator", "mame", "scummvm",
        "arcade", "racing", "rpg", "dungeon", "craft", "clash", "brawl", "pokemon",
        "niantic", "minetest", "luanti", "shatteredpixel", "unciv", "mindustry",
        "balatro", "slaythespire", "wordle", "crossword",
    )

    private val TOOLS_KEYWORDS = listOf(
        "browser", "firefox", "fennec", "cromite", "vanadium", "mull", "brave",
        "duckduckgo", "vivaldi", "opera", "chromium", "kiwi", "files", "filemanager",
        "materialfiles", "mixplorer", "solidexplorer", "cxfile", "clock", "alarm",
        "timer", "calc", "calculator", "keyboard", "gboard", "heli", "floris", "openboard",
        "futo", "launcher", "nova", "niagara", "lawnchair", "kiss", "backup", "neo.backup",
        "seedvault", "weather", "breezy", "translate", "deepl", "dictionary", "reader",
        "rss", "feeder", "freshrss", "news", "qr", "barcode", "compass", "level",
        "flashlight", "torch", "wifi", "bluetooth", "nfc", "usb", "homeassistant",
        "smarthome", "smartlife", "tuya", "ewelink", "coolkit", "smarteye", "zuhause",
        "solar", "isolarcloud", "bambu", "hue", "zigbee", "mqtt", "iot", "remote",
        "adb", "ashell", "logcat", "clipboard", "macro", "tasker", "automate", "widget",
        "wallpaper", "watchface", "icon", "font", "theme", "battery", "accubattery",
        "cpu", "disk", "storage", "clean", "microg", "telefonica", "telekom", "blau",
    )
}
