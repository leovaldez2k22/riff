package com.musicglass.desktop

import kotlin.test.*
import org.junit.Test
import java.io.File
import kotlinx.serialization.json.*

class DesignLintTest {
    private val root=File("src/main/kotlin/com/musicglass/desktop")
    private val patterns=linkedMapOf(
        "colorHex" to Regex("Color\\(0x"),
        "roundedLiteral" to Regex("RoundedCornerShape\\(\\s*[0-9.]+\\.dp"),
        "alphaLiteral" to Regex("\\.alpha\\(\\s*[0-9.]+f|\\balpha\\s*=\\s*[0-9.]+f"),
        "rawSize" to Regex("(?<![\\w.])\\d+(?:\\.\\d+)?\\.(?:dp|sp)\\b"),
        // R3.11: a float alpha anywhere in a copy(alpha = …) argument, and a float passed positionally to copy.
        // 0f/0.0f and 1f/1.0f mean "none" and "full", not styling, so the trailing lookbehind lets them through.
        "alphaExpression" to Regex("copy\\(\\s*alpha\\s*=(?:[^()]|\\([^()]*\\))*?(?<![\\w.])\\.?\\d*\\.\\d+f(?<![01]\\.0f)"),
        "positionalAlpha" to Regex("\\.copy\\(\\s*\\.?\\d*\\.\\d+f(?<![01]\\.0f)\\s*[,)]")
    )
    private val budget=Json.parseToJsonElement(checkNotNull(javaClass.getResource("/design-lint-budget.json")).readText()).jsonObject
    /** Tokens live in `ui/theme`; every other file, `ui/kit` included, must read them. */
    private fun scanned(path:String)=!path.startsWith("ui/theme/")
    /** One pattern's hit count, for the self-test's negative cases. */
    private fun caught(kind:String,source:String)=patterns.getValue(kind).findAll(source).count()
    private fun violations(path:String,source:String):List<String> {
        val allowed=budget[path]?.jsonObject
        return patterns.mapNotNull {(kind,pattern)->
            val count=pattern.findAll(source).count();val maximum=allowed?.get(kind)?.jsonPrimitive?.int?:0
            if(count>maximum)"$path $kind: $count > $maximum"else null
        }
    }
    @Test fun stylingBudgetOnlyShrinksAndUnlistedFilesCannotAddLiterals() {
        val failures=root.walkTopDown().filter{it.isFile&&it.extension=="kt"}.flatMap {file->
            val path=file.relativeTo(root).invariantSeparatorsPath
            if(!scanned(path))emptyList<String>().asSequence()
            else violations(path,file.readText()).asSequence()
        }.toList()
        assertEquals(emptyList(),failures)
    }
    @Test fun addingALiteralToACopyFailsForEveryRule() {
        val original=File(root,"ui/screens/SearchStage.kt").readText()
        for(literal in listOf("Color(0xFF123456)","RoundedCornerShape(19.dp)",".alpha(.77f)","42.sp",
            "Color.White.copy(alpha=if(x).16f else .08f)","Color.White.copy(.5f)"))
            assertTrue(violations("ui/screens/SearchStage.kt",original+"\n"+literal).isNotEmpty(),literal)
        assertTrue(violations("new/File.kt","Color(0xFF123456)").isNotEmpty())
        // A kit file is linted now; only ui/theme keeps its literals.
        assertTrue(scanned("ui/kit/ScreenComponents.kt"),"ui/kit is linted")
        assertFalse(scanned("ui/theme/RiffTheme.kt"),"ui/theme holds the tokens")
        assertTrue(violations("ui/kit/File.kt","RoundedCornerShape(19.dp)").isNotEmpty(),"a kit rounded literal")
        // Token reads and the two "none"/"full" alphas are not styling literals.
        assertEquals(0,caught("alphaExpression","Color.White.copy(alpha=RiffOpacity.rim)"),"a token alpha")
        assertEquals(0,caught("alphaExpression","copy(alpha=1f)"),"1f is full")
        assertEquals(0,caught("alphaExpression","Color.White.copy(alpha=0.0f)"),"0.0f is none")
        assertEquals(0,caught("positionalAlpha","Color.White.copy(alpha=1f)"),"1f positionally")
        assertEquals(1,caught("positionalAlpha","Color.White.copy(.5f)"),"a positional literal is caught")
    }
    @Test fun oldLabelsFontsEmojisAndBareScrollSurfacesAreGone() {
        val failures=mutableListOf<String>()
        root.walkTopDown().filter{it.isFile&&it.extension=="kt"}.forEach {file->
            val path=file.relativeTo(root).invariantSeparatorsPath;val source=file.readText()
            if(Regex("\\bLabel\\s*\\(|RiffDesign|font\\s*:\\s*FontFamily").containsMatchIn(source))failures+="$path legacy styling"
            if(!path.startsWith("ui/kit/")&&Regex("\\bLazyColumn\\s*\\(|\\.verticalScroll\\s*\\(").containsMatchIn(source))failures+="$path bare scroll"
            if(source.codePoints().anyMatch{it in 0x1f300..0x1faff||it in 0x2600..0x27bf})failures+="$path emoji"
        }
        assertEquals(emptyList(),failures)
    }
}
