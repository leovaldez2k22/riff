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
            val unsupported=runtime.execute(AudioCommand.SetPlaybackRate(3,2.05f))
            assertFalse(unsupported.success);assertTrue(unsupported.details.orEmpty().contains("AUDIO_COMMAND_REJECTED"))
            // Configuration acknowledgement only; actual tempo decoding has separate native/real-media acceptance.
            assertTrue(runtime.execute(AudioCommand.SetPlaybackRate(4,2f)).success)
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

    @Test fun protocolIs28() {
        assertEquals("riff-audio/2.8",AudioProtocol.BUILD_ID)
        assertEquals("riff-audio/${AudioProtocol.MAJOR_VERSION}.${AudioProtocol.MINOR_VERSION}",AudioProtocol.BUILD_ID)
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
        for(tag in listOf(0x00,0x10,0x14,0x7F,0xFF))assertFailsWith<IOException>("tag $tag"){decode(frame(tag.toByte()){writeLong(1)})}
    }

    @Test fun a27ClientIsRefusedAndNewCommandsAreRejectedUntilImplemented() {
        DesktopAudioRuntime({},{TestPcmOutput()},TestDecoderFactory).use{runtime->
            assertFalse(runtime.execute(AudioCommand.Handshake(1,"riff-audio/2.7",0)).success)
            assertTrue(runtime.execute(AudioCommand.Handshake(2,"riff-audio/2.8",0)).success)
            for(command in listOf(AudioCommand.PatchQueue(3,1,listOf("a"),"a"),AudioCommand.SelectEntry(4,1,"a"),AudioCommand.SetRepeatMode(5,RepeatMode.One),AudioCommand.SetCrossfade(6,true))){
                val result=runtime.execute(command)
                assertFalse(result.success,"$command")
                assertTrue(result.details.orEmpty().contains("AUDIO_COMMAND_REJECTED"))
                assertTrue(result.error.orEmpty().contains("not applied until PLAN.md Task 2."),result.error)
            }
        }
    }
}
