// From agent-buenzli v0.10.0, stacks/android/templates/StructureTest.kt. The tables BANS and SHAPES are the project's own;
// a newer version of the template replaces the part below them.
package app.congressnavi

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

private const val MAIN = "{app,core,feature}/**/src/{main,commonMain,androidMain,jvmMain}/**.kt"

/** Which files do not name what. */
internal val BANS = listOf(
    // KT-15: time comes from the clock of the container, so that tests can turn it.
    Ban(
        "NoClockSystemOutsideContainer",
        inside = listOf(MAIN),
        names = listOf("kotlin.time.Clock.System", "java.lang.System.currentTimeMillis", "java.time.Instant.now()"),
        owners = listOf(
            "app/src/main/kotlin/app/congressnavi/AppContainer.kt",
            "core/data/src/commonMain/kotlin/app/congressnavi/core/data/DataContainer.kt",
            // Writes down when somebody started to record, and nothing depends on it.
            "core/positioning/src/androidMain/kotlin/app/congressnavi/core/positioning/FileSignalLog.kt",
            "core/update/src/main/kotlin/app/congressnavi/core/update/UpdateContainer.kt",
        ),
    ),
    // ANDSEC-17: a position never ends up in the log of the phone, see AGENTS.md.
    Ban(
        "NoDirectAndroidLog",
        inside = listOf(MAIN),
        names = listOf("v", "d", "i", "w", "e", "wtf", "println").map { "android.util.Log.$it" },
    ),
    // KTTEST-05: a test waits for a condition, not for a time.
    Ban(
        "NoSleepInTests",
        inside = listOf("{app,core,feature}/**/src/{test,commonTest,jvmTest}/**.kt"),
        names = listOf("java.lang.Thread.sleep", "android.os.SystemClock.sleep"),
    ),
)

/** Places that no name describes. */
internal val SHAPES = listOf(
    // ANDUI-40: colours live in the design system.
    Shape(
        "NoRawColorOutsideTheme",
        inside = listOf("{app,feature}/**/src/main/**.kt"),
        finds = Regex("""(?<![\w.])Color\(\s*(?:\w+\s*=\s*)?0x\w+"""),
    ),
)

class StructureTest {
    @Test
    fun files_name_nothing_that_is_banned_there() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() || File(it, "settings.gradle").exists() }
        assertEquals("", problems(root, BANS, SHAPES).joinToString("\n"))
    }
}

/**
 * One row of the table: names that some files do not use.
 *
 * @property id the check id of the rule; `@Suppress("<id>") // reason: <why>` on its own line frees the statement or
 *   declaration below it, `@file:Suppress` the file.
 * @property inside the files, as globs from the project's root (`**` and a slash stand for any number of folders);
 *   each has to match a file.
 * @property names packages, classes or calls of others by their full name, each with all that is below it
 *   (`java.lang.Thread.sleep`). With `()` at the end only the call without an argument, with `*.` in front a call on
 *   any receiver.
 * @property packages the same for packages of the project; each has to exist.
 * @property but names that are allowed although [names] or [packages] covers them.
 * @property owners the files that may; one that has no need of it any more is reported.
 */
internal class Ban(
    override val id: String,
    override val inside: List<String>,
    val names: List<String> = emptyList(),
    val packages: List<String> = emptyList(),
    val but: List<String> = emptyList(),
    override val owners: List<String> = emptyList(),
) : Row {
    /** Whether the full [name] is banned; [bare] says that it is called without an argument. */
    fun covers(name: String, bare: Boolean = false) =
        coversExactly(name, bare) || ".Companion." in name && coversExactly(name.replace(".Companion.", "."), bare)

    private fun coversExactly(name: String, bare: Boolean) = but.none { name.isIn(it) } &&
        (names + packages).any { name.isIn(it) || bare && "$name()" == it || coversMember(it, name) }

    /** Whether [name], said of a receiver that the reader does not know, is banned. */
    fun coversMember(name: String) = names.any { coversMember(it, name) }

    private fun coversMember(ban: String, name: String) = ban.startsWith("*.") && ban.drop(2) in name.split('.')
}

private fun String.isIn(top: String) = startsWith("$top.") || this == top && '.' in top

/** What a [Shape] is searched in: code without comments and strings, with its strings, or all of the file. */
internal enum class Text { CODE, STRINGS, ALL }

/**
 * A row for a place that no name describes: a call without an argument, a declaration, a line of a manifest or of
 * keep rules. The files are Kotlin, `.xml`, `.pro`, `.cfg` and `.keep`; [id], [inside] and [owners] are those of a
 * [Ban].
 *
 * @property finds what is a hit. A match that ends with `(` takes the arguments of the call with it, one that begins
 *   with `<` the whole tag. The first group, where there is one, is the place: for a declaration that is matched with
 *   its annotations.
 * @property unless what makes it none, searched in the match and what it took; an argument of an inner call does not
 *   count.
 * @property text where [finds] is searched; the strings of XML and keep rules always count.
 */
internal class Shape(
    override val id: String,
    override val inside: List<String>,
    val finds: Regex,
    val unless: Regex? = null,
    val text: Text = Text.CODE,
    override val owners: List<String> = emptyList(),
) : Row

internal sealed interface Row {
    val id: String
    val inside: List<String>
    val owners: List<String>
}

/** Every place that breaks a row, and every glob, package and owner that no longer fits the project. */
internal fun problems(root: File, bans: List<Ban>, shapes: List<Shape> = emptyList()): List<String> {
    val files = root.walkTopDown()
        .onEnter { it == root || !it.name.startsWith(".") && !it.isBuildOutput(root) }
        .filter { it.isFile && it.extension in READERS }
        .associate { it.pathIn(root) to lazy { READERS.getValue(it.extension)(it.readText().removePrefix("\uFEFF")) } }
        .toSortedMap()
    val packages by lazy { files.values.mapNotNull { (it.value as? KotlinFile)?.itsPackage }.toSet() }
    return (bans + shapes).flatMap { row ->
        val matches = row.inside.associateWith { glob -> glob.asGlob().let { files.keys.filter(it::matches) } }
        val hits = matches.values.flatten().distinct().sorted().associateWith { files.getValue(it).value.hits(row) }
        matches.filterValues { it.isEmpty() }.keys
            .map { "${row.id}: no file matches $it, so nothing was checked there" } +
            (row as? Ban)?.packages.orEmpty().filter { own -> packages.none { it == own || it.isIn(own) } }
                .map { "${row.id}: no file declares the package $it, so nothing looks for it" } +
            row.owners.filter { hits[it].isNullOrEmpty() }
                .map { "${row.id}: the owner $it does not need the ban lifted, take it out of the list" } +
            (hits - row.owners.toSet()).flatMap { (path, found) ->
                found.map { (line, name) -> "$path:$line: ${row.id}: $name" }
            }
    }
}

private fun File.pathIn(root: File) = relativeTo(root).invariantSeparatorsPath

/** A folder `build` that is no package of the sources. */
private fun File.isBuildOutput(root: File) = name == "build" && "src" !in pathIn(root).split('/')

private fun String.asGlob() = Regex("""\*\*/|\*\*|[*{},]|[^*{},]+""").replace(this) {
    when (it.value) {
        "**/" -> "(?:.*/)?"
        "**" -> ".*"
        "*" -> "[^/]*"
        "{" -> "(?:"
        "," -> "|"
        "}" -> ")"
        else -> Regex.escape(it.value)
    }
}.toRegex()

private const val PART = """(?:\w+|`[^`\n]+`)"""
private val PACKAGE = Regex("""(?m)^[ \t]*package\s+($PART(?:\.$PART)*)""")
private val IMPORT = Regex("""(?m)^[ \t]*import\s+($PART(?:\.$PART)*(?:\.\*)?)(?:\s+as\s+($PART))?""")
private const val RECEIVER = """(?:(?<!\.)\.|::)\s*"""
private val NAME = Regex("""($RECEIVER)?(\b[A-Za-z_]\w*|`[^`\n]+`)((?:\s*(?:\??\.|::)\s*$PART)*)(\s*\(\s*\))?""")
private const val REASON = """[ \t]*//[ \t]*reason:[ \t]*\S.*"""
private val SUPPRESS = Regex("""(?m)^($REASON\r?\n)?[ \t]*@(file:)?Suppress\(([^)]*)\)($REASON)?[ \t]*$""")
private val ANNOTATION = Regex("""\s*@[\w:.]+""")

/** What Kotlin imports by itself, as far as a ban may want it. */
private val DEFAULT_IMPORTS = listOf("java.lang", "kotlin", "kotlin.io")

/** The end of a line, or the start of the next one, that shows that a statement goes on. */
private val GOES_ON = Regex("""(?:[=,*/%<(&|:.]|->|\?:|(?<!\+)\+|(?<!-)-|\b(?:else|by|in|is|as))$""")
private val WENT_ON = Regex("""\.|\?\.|\?:|&&|\|\||[={:]|(?:else|as|by|catch|finally|where)\b""")
private val ACCESSOR = Regex("""[gs]et\s*\(|field\s*=""")
private val CONSTRUCTOR =
    Regex("""(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:public|protected|internal|private)\s+)?constructor\b""")
private val CONDITION = Regex("""\s*(?:if|for|while)\s*\(""")
private val REFERENCE = Regex("""::\s*\w+$""")
private val PROPERTY = Regex("""\s*(?:\w+\s+)*va[lr]\b""")
private val TYPE = Regex("""\s*(?:\w+\s+)*(?:class|interface|object)\b""")
private val DO = Regex("""\s*do\b""")

/** A name in the code: where, its first part, all of it, whether a receiver stands before it, and `()` behind it. */
private class Use(val at: Int, val head: String, val name: String, val ofReceiver: Boolean, val bare: Boolean)

private val READERS: Map<String, (String) -> SourceFile> =
    mapOf("kt" to ::KotlinFile, "xml" to ::XmlFile) + listOf("pro", "cfg", "keep").associateWith { ::KeepRules }

/** The text of a file; [code] and [strings] are as long as [source], with blanks for what does not count. */
private abstract class SourceFile(val source: String, val code: String, val strings: String = code) {
    /** The check ids that are suppressed, each list with the part of the file it covers. */
    abstract val suppressions: List<Pair<List<String>, IntRange>>

    /** The line and the text of each place that breaks [row] and is not suppressed. */
    fun hits(row: Row): List<Pair<Int, String>> = when (row) {
        is Ban -> names(row)
        is Shape -> shapes(row)
    }.filter { (at, _) -> suppressions.none { (ids, where) -> row.id in ids && at in where } }
        .map { (at, name) -> lineOf(at) to name }

    private val lineStarts by lazy { listOf(0) + code.indices.filter { code[it] == '\n' }.map { it + 1 } }

    private fun lineOf(at: Int) = lineStarts.binarySearch(at).let { if (it < 0) -it - 1 else it + 1 }

    /** Where a name that [ban] covers stands; only Kotlin has names. */
    open fun names(ban: Ban): List<Pair<Int, String>> = emptyList()

    private fun shapes(shape: Shape): List<Pair<Int, String>> {
        val text = when (shape.text) {
            Text.CODE -> code
            Text.STRINGS -> strings
            Text.ALL -> source
        }
        return shape.finds.findAll(text)
            .filterNot { shape.unless?.containsMatchIn(it.value + text.takenBy(it)) ?: false }
            .map { match ->
                val place = match.groups.drop(1).firstOrNull() ?: match.groups[0]!!
                val blanks = place.value.takeWhile { it.isWhitespace() }.length
                place.range.first + blanks to place.value.trim().lineSequence().first()
            }
            .toList()
    }

    /** What belongs to [match] and stands behind it. */
    private fun String.takenBy(match: MatchResult): String {
        val from = match.range.last + 1
        return when {
            match.value.endsWith("(") && code[from - 1] == '(' -> outermost(from, closing(from - 1))
            match.value.trimStart().startsWith("<") -> substring(from, tagEnd(match.range.first).coerceAtLeast(from))
            else -> ""
        }
    }

    /** The text between two brackets without what stands in brackets of its own. */
    private fun String.outermost(from: Int, to: Int): String {
        var depth = 0
        return substring(from, to).filterIndexed { i, _ ->
            val closes = code[from + i] in ")]}"
            if (closes) depth--
            (depth == 0).also { if (code[from + i] in "([{") depth++ }
        }
    }

    private fun tagEnd(from: Int): Int {
        var quote: Char? = null
        for (at in from until code.length) {
            when {
                quote != null -> if (code[at] == quote) quote = null
                code[at] in "\"'" -> quote = code[at]
                code[at] == '>' -> return at
            }
        }
        return code.length
    }

    protected fun closing(open: Int): Int {
        var depth = 0
        for (at in open until code.length) {
            if (code[at] in "([{") depth++
            if (code[at] in ")]}" && --depth == 0) return at
        }
        return code.length
    }

    protected fun String.ids() = split(',').map { it.trim().trim('"') }
}

/** A manifest or a resource: `tools:ignore` frees its own tag when a comment with the reason stands above the tag. */
private class XmlFile(text: String) : SourceFile(text, XML_COMMENT.blank(text)) {
    override val suppressions = TAG.findAll(code).mapNotNull { tag ->
        val ids = IGNORE.find(tag.value)?.groupValues?.get(1) ?: return@mapNotNull null
        val above = source.substring(0, tag.range.first).trimEnd()
        (ids.ids() to tag.range).takeIf { XML_REASON.containsMatchIn(above) }
    }.toList()
}

/** Keep rules of the shrinker: `#suppress` below its reason frees the rule behind it. */
private class KeepRules(text: String) : SourceFile(text, KEEP_COMMENT.blank(text)) {
    override val suppressions = KEEP_SUPPRESS.findAll(source).map { match ->
        val directiveEnd = match.range.last + 1
        val from = (directiveEnd until code.length).firstOrNull { !code[it].isWhitespace() } ?: code.length
        val lineEnd = code.indexOf('\n', from).takeIf { it > 0 } ?: code.length
        val brace = code.indexOf('{', from).takeIf { it in from until lineEnd }
        match.groupValues[1].ids() to from..(brace?.let(::closing) ?: lineEnd)
    }.toList()
}

private val XML_COMMENT = Regex("""<!--[\s\S]*?(?:-->|$)""")
private val XML_REASON = Regex("""<!--\s*reason:\s*[^\s-](?:[^-]++|-(?!->))*+-->$""")
private val TAG = Regex("""<[\w.:-]+(?:\s+[\w.:-]+\s*=\s*(?:"[^"]*"|'[^']*'))*\s*/?>""")
private val IGNORE = Regex("""\btools:ignore\s*=\s*["']([^"']*)["']""")
private val KEEP_COMMENT = Regex("""#.*""")
private val KEEP_SUPPRESS =
    Regex("""(?m)^[ \t]*#[ \t]*reason:[ \t]*\S.*\r?\n[ \t]*#suppress[ \t]+([\w, ]+?)[ \t]*\r?$""")

/** This text with blanks for each match. */
private fun Regex.blank(text: String) = replace(text) { it.value.replace(Regex("""\S"""), " ") }

/** One file: the names in its code, what its imports make of them, and where a check is suppressed. */
private class KotlinFile(text: String) :
    SourceFile(text, CodeOnly(text).read(), CodeOnly(text, keepStrings = true).read()) {
    private val imports = IMPORT.findAll(code).toList()
    private val named = imports.filterNot { it.full.endsWith("*") }
        .associate { it.groupValues[2].plain().ifEmpty { it.full.substringAfterLast('.') } to it.full }
    private val stars =
        DEFAULT_IMPORTS + imports.map { it.full }.filter { it.endsWith("*") }.map { it.removeSuffix(".*") }
    override val suppressions = SUPPRESS.findAll(source).mapNotNull { match ->
        val (above, file, ids, beside) = match.destructured
        val end = match.range.last + 1
        val isCode = code[match.value.indexOf('@', above.length) + match.range.first] == '@'
        val where = if (file.isEmpty()) end..elementEnd(end) else code.indices
        (ids.ids() to where).takeIf { isCode && (above + beside).isNotEmpty() }
    }.toList()

    private val uses = NAME.findAll(IMPORT.replace(code) { it.value.replace(Regex("\\S"), " ") }).map { match ->
        val (receiver, head, rest, brackets) = match.destructured
        val bare = brackets.isNotEmpty() || rest.contains(REFERENCE)
        Use(match.groups[2]!!.range.first, head.plain(), (head + rest).plain(), receiver.isNotEmpty(), bare)
    }.toList()

    val itsPackage = PACKAGE.find(code)?.full

    override fun names(ban: Ban): List<Pair<Int, String>> {
        val inImports = imports.filter { ban.covers(it.full) }.map { it.groups[1]!!.range.first to it.full }
        val open = stars.filterNot { ban.covers("$it.*") }
        val inCode = uses.mapNotNull { use ->
            val import = named[use.head]
            when {
                use.ofReceiver -> use.name.takeIf { ban.coversMember(it) }
                import == null -> use.name.takeIf { ban.covers(it, use.bare) }
                    ?: open.map { "$it.${use.name}" }.firstOrNull { ban.covers(it, use.bare) }
                ban.covers(import) -> null // the import is the hit
                else -> (import + use.name.removePrefix(use.head)).takeIf { ban.covers(it, use.bare) }
            }?.let { use.at to it }
        }
        return inImports + inCode
    }

    private val MatchResult.full get() = groupValues[1].plain()

    private fun String.plain() = filterNot { it.isWhitespace() || it in "`?" }.replace("::", ".")

    /** Where the statement or declaration ends that begins after [start]; too early rather than too late. */
    private fun elementEnd(start: Int): Int {
        var at = start
        while (true) {
            val annotation = ANNOTATION.matchAt(code, at) ?: break
            at = annotation.range.last + 1
            if (code.startsWith("(", at)) at = closing(at) + 1
        }
        val from = at
        var typeArguments = 0
        while (at < code.length) {
            when (code[at]) {
                '(', '[', '{' -> at = closing(at)
                ')', ']', '}', ';' -> return at
                '<' -> if (code[at - 1].isLetterOrDigit()) typeArguments++
                '>' -> if (code[at - 1] != '-' && typeArguments > 0) typeArguments--
                ',' -> if (typeArguments == 0 && !TYPE.matchesAt(code, from)) return at
                '\n' -> if (!goesOn(from, at)) return at
            }
            at++
        }
        return code.length
    }

    /** Whether the element that begins at [from] goes on after the line end [at]. */
    private fun goesOn(from: Int, at: Int): Boolean {
        val next = (at until code.length).firstOrNull { !code[it].isWhitespace() } ?: return false
        val before = code.substring(from, at).trimEnd()
        return before.isBlank() || GOES_ON.containsMatchIn(before.takeLast(9)) || WENT_ON.matchesAt(code, next) ||
            ACCESSOR.matchesAt(code, next) && PROPERTY.matchesAt(code, from) ||
            CONSTRUCTOR.matchesAt(code, next) && TYPE.matchesAt(code, from) ||
            CONDITION.matchAt(code, from)?.let { closing(it.range.last) == from + before.length - 1 } ?: false ||
            code.startsWith("while", next) && DO.matchesAt(code, from)
    }
}

/** Blanks comments and the text of strings; code in a string template stays, and so does every line end. */
private class CodeOnly(private val source: String, private val keepStrings: Boolean = false) {
    private val out = source.toCharArray()
    private var at = 0

    fun read(): String {
        code(inTemplate = false)
        return String(out)
    }

    private fun code(inTemplate: Boolean) {
        var open = 0
        while (at < source.length) {
            val dollars = dollars()
            when {
                next("//") -> while (at < source.length && source[at] != '\n') blank(1)
                next("/*") -> comment()
                source.startsWith("\"", at + dollars) -> {
                    text(dollars)
                    string(if (next("\"\"\"")) "\"\"\"" else "\"", dollars.coerceAtLeast(1))
                }
                next("'") -> character()
                next("`") -> at = (source.indexOf('`', at + 1) + 1).takeIf { it > 0 } ?: source.length
                inTemplate && next("}") && open == 0 -> return
                else -> {
                    if (next("{")) open++ else if (next("}")) open--
                    at++
                }
            }
        }
    }

    private fun comment() {
        blank(2)
        while (at < source.length && !next("*/")) if (next("/*")) comment() else blank(1)
        blank(2)
    }

    private fun character() {
        at++
        text(if (next("\\")) 2 else 1)
        while (at < source.length && !next("'") && !next("\n")) text(1)
        at++
    }

    /** [dollars] is how many of them open a template in this string. */
    private fun string(quote: String, dollars: Int) {
        val raw = quote.length == 3
        at += quote.length
        while (at < source.length && !next(quote)) {
            val here = dollars()
            when {
                here >= dollars && source.startsWith("{", at + here) -> {
                    text(here + 1)
                    code(inTemplate = true)
                    text(1)
                }
                here > 0 -> text(here)
                !raw && next("\n") -> return
                else -> text(if (!raw && next("\\")) 2 else 1)
            }
        }
        at += quote.length
        while (raw && next("\"")) at++
    }

    private fun dollars(): Int {
        var end = at
        while (end < source.length && source[end] == '$') end++
        return end - at
    }

    private fun next(text: String) = source.startsWith(text, at)

    private fun text(count: Int) {
        if (keepStrings) at = minOf(at + count, source.length) else blank(count)
    }

    private fun blank(count: Int) = repeat(count) {
        if (at < source.length) {
            if (source[at] != '\n') out[at] = ' '
            at++
        }
    }
}
