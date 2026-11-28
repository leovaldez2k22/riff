package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import java.io.*
import java.sql.DriverManager
import kotlin.test.*

class PresentedSessionMigrationTest {
    @Test fun versionThreePositionRowsUpgradeWithoutLosingEitherDeck() {
        val directory=kotlin.io.path.createTempDirectory("riff-presented-migration-").toFile()
        try {
            val file=File(directory,"session.sqlite")
            val checkpoint=buildJsonObject{put("schema",1);put("revision",7);put("current","out");put("position",123)}
            DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use{connection->connection.createStatement().use{statement->
                statement.execute("CREATE TABLE session_checkpoint(scope TEXT NOT NULL PRIMARY KEY,revision INTEGER NOT NULL,payload TEXT NOT NULL,updated_ms INTEGER NOT NULL)")
                statement.execute("CREATE TABLE session_position(scope TEXT NOT NULL PRIMARY KEY,revision INTEGER NOT NULL,entry_id TEXT NOT NULL,position_ms INTEGER NOT NULL,secondary_id TEXT,secondary_ms INTEGER NOT NULL,updated_ms INTEGER NOT NULL)")
                statement.execute("PRAGMA user_version=3")
                connection.prepareStatement("INSERT INTO session_checkpoint VALUES('default',7,?,0)").use{it.setString(1,checkpoint.toString());it.executeUpdate()}
                statement.execute("INSERT INTO session_position VALUES('default',7,'out',9500,'in',1500,1)")
            }}
            DesktopSessionRepository(directory).use{repository->
                val old=assertNotNull(repository.load())
                assertEquals(9500,old.getValue("position").jsonPrimitive.long)
                assertEquals(1500,old.getValue("secondaryPosition").jsonPrimitive.long)
                repository.savePosition(7,"out",9700,"in",1700,"in",true)
                assertEquals("in",repository.load()!!.getValue("presented").jsonPrimitive.content)
                assertFailsWith<IllegalArgumentException>{repository.savePosition(7,"out",9700,"in",1700,"unrelated")}
                assertEquals("ok",repository.pragma("integrity_check"))
            }
            DesktopSessionRepository(directory).use{repository->assertEquals("in",repository.load()!!.getValue("presented").jsonPrimitive.content)}
            DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use{connection->connection.createStatement().use{statement->
                statement.executeQuery("PRAGMA user_version").use{it.next();assertEquals(4,it.getInt(1))}
            }}
        }finally{directory.deleteRecursively()}
    }
    @Test fun aRestoredIncomingStartAtZeroSurvivesTheWorkerCommandWire() {
        val command=AudioCommand.LoadQueue(1,listOf("out","in"),startPositionMs=FixtureTracks.all.first().durationMs-2000,crossfadeEnabled=true,incomingPresented=true)
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
        assertEquals(command,AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))))
        val anchors=java.util.concurrent.CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
        val root=kotlin.io.path.createTempDirectory("riff-presented-zero-").toFile()
        try {DesktopAudioRuntime({if(it is AudioEvent.ClockAnchor)anchors+=it},{TestPcmOutput()},TestDecoderFactory,analysisDirectory=root).use{runtime->
            for(id in command.trackIds)assertTrue(runtime.execute(AudioCommand.PrepareSource(2,id,FixtureTracks.all.first().id,0)).success)
            assertTrue(runtime.execute(command).success)
            val anchor=anchors.last()
            assertEquals("out",anchor.currentEntryId)
            assertEquals("in",anchor.presentation?.entryId)
            assertEquals(0,anchor.presentation?.positionMs)
        }}finally{root.deleteRecursively()}
    }
}
