package com.musicglass.desktop

import java.io.*
import kotlin.test.*

class PhaseOneProtocolSafetyTest {
    @Test fun trailingBytesAndOversizedQueueAreRejectedBeforeDispatch() {
        val encoded=ByteArrayOutputStream().also {AudioIpcTransport.writeCommand(DataOutputStream(it),AudioCommand.SetPlaying(8,true))}.toByteArray()
        val tampered=encoded.copyOf(encoded.size+1)
        java.nio.ByteBuffer.wrap(tampered).putInt(encoded.size-4+1)
        assertFailsWith<IllegalArgumentException>{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(tampered)))}
        val attack=ByteArrayOutputStream();DataOutputStream(attack).use{out->out.writeInt(13);out.writeByte(AudioIpcTransport.TAG_CMD_LOAD_QUEUE.toInt());out.writeLong(1);out.writeInt(Int.MAX_VALUE)}
        assertFailsWith<IllegalArgumentException>{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(attack.toByteArray())))}
    }
    @Test fun mismatchedWorkerBuildAndOutOfRangeSpeedAreExplicitFailures() {
        DesktopAudioRuntime({}, {TestPcmOutput()},TestDecoderFactory).use {runtime->
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/old",0)).success)
            assertTrue(runtime.execute(AudioCommand.Handshake(2,AudioProtocol.BUILD_ID,0)).success)
            // PLAN.md Task 3.9: speed is set per entry (SetEntryRate); the old engine-wide SetPlaybackRate is gone.
            val unsupported=runtime.execute(AudioCommand.SetEntryRate(3,"entry",2.05f))
            assertFalse(unsupported.success);assertTrue(unsupported.details.orEmpty().contains("AUDIO_COMMAND_REJECTED"))
            // Configuration acknowledgement only; actual tempo decoding has separate native/real-media acceptance.
            assertTrue(runtime.execute(AudioCommand.SetEntryRate(4,"entry",2f)).success)
        }
    }

    // --- Protocol 2.8 (PLAN.md Task 2.3) ---

    private fun encode(command:AudioCommand)=ByteArrayOutputStream().also{AudioIpcTransport.writeCommand(DataOutputStream(it),command)}.toByteArray()
    private fun decode(bytes:ByteArray)=AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes)))
    /** A hand-built frame, so the decoder's own bounds are tested, not just the encoder's. */
    private fun frame(tag:Byte,body:DataOutputStream.()->Unit):ByteArray{
        val payload=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeByte(tag.toInt());body();flush()}}.toByteArray()
        return ByteArrayOutputStream().also{DataOutputStream(it).apply{writeInt(payload.size);write(payload);flush()}}.toByteArray()
    }

    @Test fun protocolIs225() {
        // 2.9 (PLAN.md Task 2.10) added PrepareSources and NeedSource; 2.10 (Task 2.12) added SetEntryRate;
        // 2.11 (Task 3.9) removed SetPlaybackRate, SetDSPConfig and FeatureSpectrumFrame.
        assertEquals("riff-audio/2.27",AudioProtocol.BUILD_ID)
        assertEquals("riff-audio/${AudioProtocol.MAJOR_VERSION}.${AudioProtocol.MINOR_VERSION}",AudioProtocol.BUILD_ID)
    }

    @Test fun privateCookieEventsRoundTripAndRejectUnexpectedData() {
        val owner = musicScopeFor("ipc-fixture")
        val secret = "invented-rotation"
        val event = AudioEvent.MusicCookiesRotated(owner, 9, MusicCookieRotation(mapOf("SIDCC" to secret)))
        val bytes = ByteArrayOutputStream().also { AudioIpcTransport.writeEvent(DataOutputStream(it), event) }
        fun read(frame: ByteArray) = AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(frame)))
        val decoded = assertIs<AudioEvent.MusicCookiesRotated>(read(bytes.toByteArray()))
        assertEquals(owner, decoded.accountScope)
        assertEquals(9L, decoded.sessionSequence)
        assertEquals(mapOf("SIDCC" to secret), decoded.rotation.values)
        assertFalse(decoded.toString().contains(secret))
        assertFalse(decoded.rotation.toString().contains(secret))
        fun rotation(scope: String, sequence: Long, count: Int, vararg fields: Pair<String, String>) =
            frame(AudioIpcTransport.TAG_EVT_MUSIC_COOKIES) {
                writeUTF(scope)
                writeLong(sequence)
                writeByte(count)
                fields.forEach { (name, value) -> writeUTF(name); writeUTF(value) }
            }
        for (invalid in listOf(
            rotation("guest", 9, 1, "SIDCC" to secret),
            rotation(owner, 0, 1, "SIDCC" to secret),
            rotation(owner, 9, 6),
            rotation(owner, 9, 1, "SAPISID" to secret),
            rotation(owner, 9, 1, "SIDCC" to "bad;value"),
            rotation(owner, 9, 1, "SIDCC" to "x".repeat(4097)),
            rotation(owner, 9, 2, "SIDCC" to secret, "SIDCC" to secret)
        )) assertFailsWith<IllegalArgumentException> { read(invalid) }
    }

    @Test fun newCommandsRoundTrip() {
        val largest=List(AudioProtocol.MAX_QUEUE_ENTRIES){"%036d".format(it)}
        val commands=listOf(
            AudioCommand.PatchQueue(1,7,listOf("a","b","c"),"b"),
            AudioCommand.PatchQueue(2,Long.MAX_VALUE,largest,largest.last()),
            AudioCommand.PatchQueue(3,0,listOf("x".repeat(AudioProtocol.MAX_ENTRY_ID_BYTES)),"x".repeat(AudioProtocol.MAX_ENTRY_ID_BYTES)),
            AudioCommand.PatchQueue(4,1,listOf("é".repeat(128)),"é".repeat(128)),
            AudioCommand.SelectEntry(5,8,"b",65_000),AudioCommand.SelectEntry(6,0,"a"),
            AudioCommand.SetCrossfade(9,true,1000),AudioCommand.SetCrossfade(10,false,12000),AudioCommand.SetCrossfade(11,true)
        )+RepeatMode.entries.mapIndexed{index,mode->AudioCommand.SetRepeatMode(20L+index,mode)}
        for(command in commands)assertEquals(command,decode(encode(command)))
    }

    @Test fun clockAnchorCarriesTheQueueRevision() {
        val anchor=AudioEvent.ClockAnchor(1,2,3,4,48000,5,6f,1f,"a","b",7,queueRevision=42)
        val bytes=ByteArrayOutputStream().also{AudioIpcTransport.writeEvent(DataOutputStream(it),anchor)}.toByteArray()
        assertEquals(anchor,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(bytes))))
        assertEquals(0,AudioEvent.ClockAnchor(1,2,3,4,48000,5,6f).queueRevision)
        val withLength=anchor.copy(lengthEntryId="a",lengthMs=215_000)
        val lengthBytes=ByteArrayOutputStream().also{AudioIpcTransport.writeEvent(DataOutputStream(it),withLength)}.toByteArray()
        assertEquals(withLength,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(lengthBytes))),"the decoded length travels with the anchor")
    }

    @Test fun bufferingStateCarriesTheLoadedPosition() {
        val event=AudioEvent.BufferingState(1,2,false,90_000)
        val bytes=ByteArrayOutputStream().also{AudioIpcTransport.writeEvent(DataOutputStream(it),event)}.toByteArray()
        assertEquals(event,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(bytes))))
    }

    @Test fun outOfBoundsCommandsCanBeNeitherSentNorAccepted() {
        val tooLong="x".repeat(AudioProtocol.MAX_ENTRY_ID_BYTES+1)
        val twoByteChars="é".repeat(129) // 129 characters, 258 bytes
        val bad=listOf(
            AudioCommand.PatchQueue(1,0,emptyList(),"a"),
            AudioCommand.PatchQueue(1,0,List(AudioProtocol.MAX_QUEUE_ENTRIES+1){"e$it"},"e0"),
            AudioCommand.PatchQueue(1,0,listOf(tooLong),tooLong),
            AudioCommand.PatchQueue(1,0,listOf(twoByteChars),twoByteChars),
            AudioCommand.PatchQueue(1,0,listOf(" "),"  "),
            AudioCommand.PatchQueue(1,0,listOf("a","a"),"a"),
            AudioCommand.PatchQueue(1,0,listOf("a","b"),"c"),
            AudioCommand.PatchQueue(1,-1,listOf("a"),"a"),
            AudioCommand.SelectEntry(1,-1,"a"),AudioCommand.SelectEntry(1,0,""),AudioCommand.SelectEntry(1,0,tooLong),
            AudioCommand.SelectEntry(1,0,"a",-1),AudioCommand.SelectEntry(1,0,"a",86_400_001),
            AudioCommand.SetCrossfade(1,true,999),AudioCommand.SetCrossfade(1,true,12001)
        )
        for(command in bad)assertFailsWith<IllegalArgumentException>("encoder accepted $command"){encode(command)}
        // The decoder applies the same bounds to frames the encoder would never write.
        val decoderBad=listOf(
            frame(AudioIpcTransport.TAG_CMD_PATCH_QUEUE){writeLong(1);writeLong(0);writeInt(Int.MAX_VALUE)},
            frame(AudioIpcTransport.TAG_CMD_PATCH_QUEUE){writeLong(1);writeLong(0);writeInt(0);writeUTF("a")},
            frame(AudioIpcTransport.TAG_CMD_PATCH_QUEUE){writeLong(1);writeLong(0);writeInt(1);writeUTF(tooLong);writeUTF(tooLong)},
            frame(AudioIpcTransport.TAG_CMD_PATCH_QUEUE){writeLong(1);writeLong(0);writeInt(2);writeUTF("a");writeUTF("a");writeUTF("a")},
            frame(AudioIpcTransport.TAG_CMD_SELECT_ENTRY){writeLong(1);writeLong(0);writeUTF("a");writeLong(-5)},
            frame(AudioIpcTransport.TAG_CMD_SET_CROSSFADE){writeLong(1);writeBoolean(true);writeInt(0)}
        )
        for(bytes in decoderBad)assertFailsWith<IllegalArgumentException>{decode(bytes)}
        assertFailsWith<IOException>{decode(frame(AudioIpcTransport.TAG_CMD_SET_REPEAT){writeLong(1);writeUTF("Sometimes")})}
        // Trailing bytes after a valid 2.8 command are still refused.
        val valid=encode(AudioCommand.SelectEntry(1,0,"a"));val tampered=valid.copyOf(valid.size+1)
        java.nio.ByteBuffer.wrap(tampered).putInt(valid.size-4+1)
        assertFailsWith<IllegalArgumentException>{decode(tampered)}
    }

    @Test fun unknownCommandTagsAreRejected() {
        for(tag in listOf(0x00,0x10,0x16,0x7F,0xFF))assertFailsWith<IOException>("tag $tag"){decode(frame(tag.toByte()){writeLong(1)})}
    }

    @Test fun olderClientsAreRefusedAndQueueCommandsNeedAQueue() {
        DesktopAudioRuntime({},{TestPcmOutput()},TestDecoderFactory).use{runtime->
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.7",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.8",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.9",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.10",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.11",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.12",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.13",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.14",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.15",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.16",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.19",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.22",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.24",0)).success)
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.26",0)).success)
            assertTrue(runtime.execute(AudioCommand.Handshake(2,"riff-audio/2.27",0)).success)
            // PatchQueue (Task 2.5) and SelectEntry (Task 2.8) are applied now; before any queue they are refused cleanly.
            for(command in listOf(AudioCommand.PatchQueue(3,1,listOf("a"),"a"),AudioCommand.SelectEntry(4,1,"a"))){
                val result=runtime.execute(command)
                assertFalse(result.success,"$command")
                assertTrue(result.error.orEmpty().contains("No queue is loaded"),result.error)
            }
        }
    }

    // --- Protocol 2.9 (PLAN.md Task 2.10) ---

    @Test fun preparedSourcesAndNeedSourceRoundTrip() {
        val hints=com.musicglass.desktop.automix.TransitionHints(true,true,"Album",listOf(0L..1000L))
        val batch=AudioCommand.PrepareSources(7,listOf(PreparedSource("a","file.flac"),PreparedSource("é".repeat(128),"youtube:x",99,1.5f,hints)))
        assertEquals(batch,decode(encode(batch)))
        val largest=AudioCommand.PrepareSources(8,List(AudioProtocol.MAX_PREPARED_SOURCES){PreparedSource("e$it","s$it")})
        assertEquals(largest,decode(encode(largest)))
        val need=AudioEvent.NeedSource(3,4,"entry-9")
        val bytes=ByteArrayOutputStream().also{AudioIpcTransport.writeEvent(DataOutputStream(it),need)}.toByteArray()
        assertEquals(need,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(bytes))))
    }

    @Test fun outOfBoundsSourceBatchesCanBeNeitherSentNorAccepted() {
        val bad=listOf(
            AudioCommand.PrepareSources(1,emptyList()),
            AudioCommand.PrepareSources(1,List(AudioProtocol.MAX_PREPARED_SOURCES+1){PreparedSource("e$it","s")}),
            AudioCommand.PrepareSources(1,listOf(PreparedSource("a","s"),PreparedSource("a","t"))),
            AudioCommand.PrepareSources(1,listOf(PreparedSource(" ","s"))),
            AudioCommand.PrepareSources(1,listOf(PreparedSource("x".repeat(AudioProtocol.MAX_ENTRY_ID_BYTES+1),"s"))),
            AudioCommand.PrepareSources(1,listOf(PreparedSource("a"," "))),
        )
        for(command in bad)assertFailsWith<IllegalArgumentException>("encoder accepted $command"){encode(command)}
        assertFailsWith<IllegalArgumentException>{decode(frame(AudioIpcTransport.TAG_CMD_PREPARE_SOURCES){writeLong(1);writeInt(Int.MAX_VALUE)})}
        assertFailsWith<IllegalArgumentException>{decode(frame(AudioIpcTransport.TAG_CMD_PREPARE_SOURCES){writeLong(1);writeInt(0)})}
        assertFailsWith<IllegalArgumentException>{AudioIpcTransport.writeEvent(DataOutputStream(ByteArrayOutputStream()),AudioEvent.NeedSource(1,1,""))}
    }

    // --- Protocol 2.10 (PLAN.md Task 2.12) ---

    @Test fun entryRatesRoundTripAndBadRatesAreNeitherSentNorAccepted() {
        for(command in listOf(AudioCommand.SetEntryRate(5,"entry-1",1.5f),AudioCommand.SetEntryRate(6,"é".repeat(128),.5f),AudioCommand.SetEntryRate(7,"e",2f)))
            assertEquals(command,decode(encode(command)))
        for(rate in listOf(.45f,2.05f,1.123f,Float.NaN))assertFailsWith<IllegalArgumentException>("rate $rate"){encode(AudioCommand.SetEntryRate(8,"e",rate))}
        assertFailsWith<IllegalArgumentException>{encode(AudioCommand.SetEntryRate(9," ",1f))}
        assertFailsWith<IllegalArgumentException>{encode(AudioCommand.SetEntryRate(9,"x".repeat(257),1f))}
        // Hand-built frames: the decoder applies the same bounds.
        assertFailsWith<IllegalArgumentException>{decode(frame(AudioIpcTransport.TAG_CMD_SET_ENTRY_RATE){writeLong(1);writeUTF("e");writeFloat(3f);writeInt(0)})}
        assertFailsWith<IllegalArgumentException>{decode(frame(AudioIpcTransport.TAG_CMD_SET_ENTRY_RATE){writeLong(1);writeUTF("");writeFloat(1f);writeInt(0)})}
    }
}
