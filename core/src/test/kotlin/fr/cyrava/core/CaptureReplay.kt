package fr.cyrava.core

/**
 * Relit une capture de diagnostic rangée dans les ressources de test (`core/src/test/resources/…`) et
 * reconstruit l'écran capturé, pour le rejouer dans le vrai moteur. Les captures du dépôt sont nettoyées :
 * texte gardé seulement dans la fenêtre de cookies, noms de sites remplacés, reste de la page sans texte.
 * Les valeurs omises (format « compact ») reprennent les valeurs par défaut de l'export : faux pour les
 * états, vrai pour « enabled » et « visible ».
 */
object CaptureReplay {

    /** Texte d'une ressource de test (chemin relatif aux ressources, sans « / » au début). */
    fun resourceText(path: String): String =
        (CaptureReplay::class.java.classLoader.getResourceAsStream(path) ?: error("capture introuvable : $path"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    /** Paquet et écran (racine avec ses clés) de la capture. */
    fun load(path: String): Pair<String, SnapshotNode> {
        @Suppress("UNCHECKED_CAST")
        val doc = Json(resourceText(path)).value() as Map<String, Any?>
        val pkg = doc["package"] as String
        @Suppress("UNCHECKED_CAST")
        val root = node(doc["root"] as Map<String, Any?>)
        return pkg to root.assignKeys()
    }

    /**
     * Capture lue en objets modifiables (dictionnaires et listes), pour simuler la réaction d'une fenêtre :
     * un test change un état (« checked », « enabled ») ou retire un élément, puis reconstruit l'écran avec
     * [build].
     */
    @Suppress("UNCHECKED_CAST")
    fun document(path: String): MutableMap<String, Any?> = Json(resourceText(path)).value() as MutableMap<String, Any?>

    /** Écran (racine avec ses clés) d'une capture lue avec [document]. */
    @Suppress("UNCHECKED_CAST")
    fun build(doc: Map<String, Any?>): SnapshotNode = node(doc["root"] as Map<String, Any?>).assignKeys()

    fun screen(path: String): Screen {
        val (pkg, root) = load(path)
        return Screen(pkg, root)
    }

    private fun flag(m: Map<String, Any?>, key: String, default: Boolean = false): Boolean =
        (m[key] as? Boolean) ?: default

    @Suppress("UNCHECKED_CAST")
    private fun node(m: Map<String, Any?>): SnapshotNode {
        val b = (m["bounds"] as? List<Any?>)?.map { (it as Number).toInt() }
        val n = SnapshotNode(
            className = m["class"] as? String ?: "android.view.View",
            text = m["text"] as? String,
            contentDescription = m["contentDescription"] as? String,
            viewId = m["viewId"] as? String,
            isClickable = flag(m, "clickable"),
            isFocusable = flag(m, "focusable"),
            isFocused = flag(m, "focused"),
            isSelected = flag(m, "selected"),
            isCheckable = flag(m, "checkable"),
            isChecked = flag(m, "checked"),
            isEnabled = flag(m, "enabled", default = true),
            isScrollable = flag(m, "scrollable"),
            isPassword = flag(m, "password"),
            isAccessibilityDataSensitive = flag(m, "accessibilityDataSensitive"),
            isVisibleToUser = flag(m, "visible", default = true),
            bounds = if (b != null && b.size == 4) Bounds(b[0], b[1], b[2], b[3]) else Bounds.EMPTY,
            isEditable = flag(m, "editable"),
            isExpandable = flag(m, "expandable"),
            stateDescription = m["stateDescription"] as? String,
            supplementalDescription = m["supplementalDescription"] as? String,
            webRole = m["webRole"] as? String,
            extrasSummary = m["extras"] as? String,
        )
        (m["children"] as? List<Any?>)?.forEach { c -> n.addChild(node(c as Map<String, Any?>)) }
        if (flag(m, "captureStopped") || m["childrenOmitted"] != null) n.childrenOmitted = true
        return n
    }

    /**
     * Lecteur JSON minimal, réservé aux tests : un écran de navigateur dépasse les 64 niveaux
     * d'imbrication que [MiniJson] accepte (limite volontaire pour les fichiers importés dans l'appli).
     */
    private class Json(private val s: String) {
        private var i = 0

        fun value(): Any? {
            ws()
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { i += 4; true }
                'f' -> { i += 5; false }
                'n' -> { i += 4; null }
                else -> if (c == '-' || c.isDigit()) num() else error("JSON inattendu à la position $i")
            }
        }

        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        private fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++; ws()
            if (s[i] == '}') { i++; return m }
            while (true) {
                ws(); val k = str(); ws(); i++ // ':'
                m[k] = value(); ws()
                if (s[i++] == '}') return m
            }
        }

        private fun arr(): List<Any?> {
            val l = ArrayList<Any?>()
            i++; ws()
            if (s[i] == ']') { i++; return l }
            while (true) {
                l.add(value()); ws()
                if (s[i++] == ']') return l
            }
        }

        private fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
        }

        private fun str(): String {
            val sb = StringBuilder()
            i++ // '"'
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }
    }
}
