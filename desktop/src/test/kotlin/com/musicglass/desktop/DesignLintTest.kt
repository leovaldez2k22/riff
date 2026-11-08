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
        "rawSize" to Regex("(?<![\\w.])\\d+(?:\\.\\d+)?\\.(?:dp|sp)\\b")
    )
    private val budget=Json.parseToJsonElement(checkNotNull(javaClass.getResource("/design-lint-budget.json")).readText()).jsonObject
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
            if(path.startsWith("ui/theme/")||path.startsWith("ui/kit/"))emptyList<String>().asSequence()
            else violations(path,file.readText()).asSequence()
        }.toList()
        assertEquals(emptyList(),failures)
    }
    @Test fun addingALiteralToACopyFailsForEveryRule() {
        val original=File(root,"ui/screens/SearchStage.kt").readText()
        for(literal in listOf("Color(0xFF123456)","RoundedCornerShape(19.dp)",".alpha(.77f)","42.sp"))
            assertTrue(violations("ui/screens/SearchStage.kt",original+"\n"+literal).isNotEmpty(),literal)
        assertTrue(violations("new/File.kt","Color(0xFF123456)").isNotEmpty())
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
