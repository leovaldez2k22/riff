package com.musicglass.desktop

import java.io.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * High-performance framed IPC transport for AudioCommand, AudioResult, and AudioEvent.
 * Uses 4-byte big-endian framing with strict payload limits (1 MiB max) and monotonic sequencing.
 */
internal object AudioIpcTransport {
    const val MAX_FRAME_SIZE = 1024 * 1024 // 1 MiB maximum frame size

    // Message type tags
    const val TAG_CMD_HANDSHAKE: Byte = 0x01
    const val TAG_CMD_LOAD_QUEUE: Byte = 0x02
    const val TAG_CMD_SET_PLAYING: Byte = 0x03
    const val TAG_CMD_SEEK: Byte = 0x04
    const val TAG_CMD_SET_VOLUME: Byte = 0x05
    // 0x06 (SetPlaybackRate), 0x07 (SetDSPConfig) and event 0x24 (FeatureSpectrumFrame) were removed in 2.11; an old frame is an unknown tag.
    const val TAG_CMD_PREPARE_SOURCE: Byte = 0x08
    const val TAG_CMD_SHUTDOWN: Byte = 0x09
    const val TAG_CMD_PROBE_MEDIA: Byte = 0x0A
    const val TAG_CMD_SLEEP:Byte=0x0B
    const val TAG_CMD_DIAGNOSTICS:Byte=0x0C
    const val TAG_CMD_CANCEL:Byte=0x0D
    const val TAG_CMD_LOOK_AHEAD:Byte=0x31

    const val TAG_CMD_CANONICAL_DSP:Byte=0x0E
    // Protocol 2.8 (PLAN.md Task 2.3). 0x10 is the result tag, so these continue at 0x0F and 0x11.
    const val TAG_CMD_PATCH_QUEUE:Byte=0x0F
    const val TAG_CMD_SELECT_ENTRY:Byte=0x11
    const val TAG_CMD_SET_REPEAT:Byte=0x12
    const val TAG_CMD_SET_CROSSFADE:Byte=0x13
    /** Protocol 2.9 (PLAN.md Task 2.10). */
    const val TAG_CMD_PREPARE_SOURCES:Byte=0x14
    /** Protocol 2.10 (PLAN.md Task 2.12). */
    const val TAG_CMD_SET_ENTRY_RATE:Byte=0x15

    const val TAG_CMD_SET_BLEND:Byte=0x16
    /** Protocol 2.26 (T9.1/T9.6): the live-edge jump. Above the event range, which 0x20-0x2F occupies. */
    const val TAG_CMD_SEEK_LIVE:Byte=0x30

    const val TAG_RESULT: Byte = 0x10

    const val TAG_EVT_PLAYBACK_STATE: Byte = 0x20
    const val TAG_EVT_CLOCK_ANCHOR: Byte = 0x21
    const val TAG_EVT_TRANSITION: Byte = 0x22
    const val TAG_EVT_BUFFERING: Byte = 0x23
    const val TAG_EVT_FAULT: Byte = 0x25
    const val TAG_EVT_NEED_SOURCE: Byte = 0x26
    const val TAG_EVT_MUSIC_COOKIES: Byte = 0x2A

    private fun writeSleep(out:DataOutputStream,plan:SleepPlan){out.writeInt(plan.mode.ordinal);out.writeLong(plan.deadlineMs);out.writeInt(plan.songsLeft);out.writeLong(plan.fadeMs)}
    private fun readSleep(input:DataInputStream)=SleepPlan(SleepMode.entries.getOrNull(input.readInt())?:throw IOException("Unknown sleep mode"),input.readLong(),input.readInt(),input.readLong())

    private fun writeTransitionHints(out:DataOutputStream,hints:com.musicglass.desktop.automix.TransitionHints){
        val value=com.musicglass.desktop.automix.checkedTransitionHints(hints)
        out.writeBoolean(value.isMusic);out.writeBoolean(value.classical);out.writeUTF(value.album);out.writeInt(value.trackNumber?:0)
        out.writeInt(value.vocals.size);value.vocals.forEach{out.writeLong(it.first);out.writeLong(it.last)};out.writeBoolean(value.isLive);out.writeBoolean(value.isVideo);out.writeBoolean(value.supportedSource);out.writeUTF(value.tempoKey)
    }
    private fun readTransitionHints(input:DataInputStream):com.musicglass.desktop.automix.TransitionHints{
        val music=input.readBoolean();val classical=input.readBoolean();val album=input.readUTF();val number=input.readInt()
        require(number in 0..1000000);val count=input.readInt();require(count in 0..8192)
        return com.musicglass.desktop.automix.checkedTransitionHints(com.musicglass.desktop.automix.TransitionHints(music,classical,album,List(count){input.readLong()..input.readLong()},number.takeIf{it>0},input.readBoolean(),input.readBoolean(),input.readBoolean(),input.readUTF()))
    }

    const val TAG_CMD_SKIP_ALL_SILENCE:Byte=0x29
    const val TAG_CMD_SKIP_END_SILENCE:Byte=0x17
    const val TAG_CMD_STREAMING_POLICY:Byte=0x18
    const val TAG_CMD_OUTPUT_DEVICE:Byte=0x19
    const val TAG_CMD_LIST_OUTPUT_DEVICES:Byte=0x1A

    const val TAG_CMD_SING:Byte=0x1E
    const val TAG_CMD_SING_SOURCE:Byte=0x1F
    private fun writeSingReference(out:DataOutputStream,value:String?){checkedSingReference(value);out.writeBoolean(value!=null);value?.let(out::writeUTF)}
    private fun readSingReference(input:DataInputStream)=checkedSingReference(if(input.readBoolean())input.readUTF()else null)
    const val TAG_CMD_VISUALIZER:Byte=0x1D
    const val TAG_EVT_VISUALIZER:Byte=0x28
    const val TAG_CMD_WATCH_OUTPUT:Byte=0x1C
    const val TAG_EVT_OUTPUT_ROUTE:Byte=0x27
    const val TAG_CMD_MUSIC_SESSION:Byte=0x1B

    // --- Command Serialization ---

    fun writeCommand(out: DataOutputStream, cmd: AudioCommand) {
        val baos = ByteArrayOutputStream()
        val dataOut = DataOutputStream(baos)

        when (cmd) {
            is AudioCommand.SetSing -> {require(cmd.generation>0);baos.write(TAG_CMD_SING.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.generation);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.AcquireSingSource -> {require(cmd.entryId.isNotBlank()&&cmd.entryId.toByteArray().size<=256&&java.util.UUID.fromString(cmd.transfer).toString()==cmd.transfer);baos.write(TAG_CMD_SING_SOURCE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(cmd.entryId);dataOut.writeUTF(cmd.transfer)}
            is AudioCommand.SetVisualizer -> {require(cmd.generation>0);baos.write(TAG_CMD_VISUALIZER.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.generation);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.WatchOutput -> {require(cmd.generation>0);baos.write(TAG_CMD_WATCH_OUTPUT.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.generation);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.MusicSessionUpdate -> {
                baos.write(TAG_CMD_MUSIC_SESSION.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.sequence);dataOut.writeBoolean(cmd.session!=null)
                cmd.session?.bytes()?.let{bytes->try{dataOut.writeInt(bytes.size);dataOut.write(bytes)}finally{bytes.fill(0)}}
            }

            is AudioCommand.PatchQueue -> {
                checkedQueueCommand(cmd);baos.write(TAG_CMD_PATCH_QUEUE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.revision)
                dataOut.writeInt(cmd.entryIds.size);cmd.entryIds.forEach(dataOut::writeUTF);dataOut.writeUTF(cmd.currentEntryId)
            }
            is AudioCommand.SelectEntry -> {checkedQueueCommand(cmd);baos.write(TAG_CMD_SELECT_ENTRY.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeLong(cmd.revision);dataOut.writeUTF(cmd.entryId);dataOut.writeLong(cmd.positionMs)}
            is AudioCommand.SetRepeatMode -> {baos.write(TAG_CMD_SET_REPEAT.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(cmd.mode.name)}
            is AudioCommand.SetBlend -> {checkedQueueCommand(cmd);baos.write(TAG_CMD_SET_BLEND.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(cmd.mode.wire);dataOut.writeInt(cmd.durationMs);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.ListOutputDevices -> {baos.write(TAG_CMD_LIST_OUTPUT_DEVICES.toInt());dataOut.writeLong(cmd.requestId)}
            is AudioCommand.SetOutputDevice -> {checkedOutputDeviceId(cmd.endpointId);baos.write(TAG_CMD_OUTPUT_DEVICE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeBoolean(cmd.endpointId!=null);cmd.endpointId?.let(dataOut::writeUTF)}
            is AudioCommand.SetStreamingPolicy -> {
                val policy=cmd.policy.checked();baos.write(TAG_CMD_STREAMING_POLICY.toInt());dataOut.writeLong(cmd.requestId)
                dataOut.writeUTF(policy.unmeteredQuality.key);dataOut.writeUTF(policy.meteredQuality.key);dataOut.writeBoolean(policy.dataSaver);dataOut.writeLong(policy.cacheSizeBytes)
            }
            is AudioCommand.SetSkipAllSilence -> {baos.write(TAG_CMD_SKIP_ALL_SILENCE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.SetSkipEndSilence -> {baos.write(TAG_CMD_SKIP_END_SILENCE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeBoolean(cmd.enabled)}
            is AudioCommand.SetCrossfade -> {checkedQueueCommand(cmd);baos.write(TAG_CMD_SET_CROSSFADE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeBoolean(cmd.enabled);dataOut.writeInt(cmd.durationMs)}
            is AudioCommand.Handshake -> {
                baos.write(TAG_CMD_HANDSHAKE.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeUTF(cmd.clientBuild)
                dataOut.writeLong(cmd.processNonce)
            }
            is AudioCommand.LoadQueue -> {
                baos.write(TAG_CMD_LOAD_QUEUE.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeInt(cmd.trackIds.size)
                for (id in cmd.trackIds) dataOut.writeUTF(id)
                dataOut.writeInt(cmd.startIndex)
                dataOut.writeLong(cmd.startPositionMs)
                dataOut.writeLong(cmd.secondaryPositionMs)
                dataOut.writeBoolean(cmd.crossfadeEnabled)
                dataOut.writeUTF(cmd.repeatMode.name)
                dataOut.writeBoolean(cmd.incomingPresented)
            }
            is AudioCommand.SetPlaying -> {
                baos.write(TAG_CMD_SET_PLAYING.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeBoolean(cmd.isPlaying)
            }
            is AudioCommand.Seek -> {
                baos.write(TAG_CMD_SEEK.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeLong(cmd.positionMs)
                dataOut.writeLong(cmd.timelineEpoch)
            }
            is AudioCommand.SetVolume -> {
                baos.write(TAG_CMD_SET_VOLUME.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeFloat(cmd.volume)
            }
            is AudioCommand.SetCanonicalDSP -> {
                baos.write(TAG_CMD_CANONICAL_DSP.toInt());dataOut.writeLong(cmd.requestId)
                val c=checkedEqualizer(cmd.equalizer)
                dataOut.writeBoolean(c.enabled);dataOut.writeInt(c.mode.ordinal);dataOut.writeInt(c.toneX);dataOut.writeInt(c.toneY);dataOut.writeBoolean(c.focused)
                c.manual.forEach{dataOut.writeFloat(it)};dataOut.writeUTF(c.preset);dataOut.writeFloat(c.balance);dataOut.writeFloat(cmd.boost);dataOut.writeFloat(cmd.trim);dataOut.writeBoolean(cmd.normalize)
                // Protocol 2.26 (AUDIO-13): the Riff+ output stage, applied under the runtime's generation guard.
                dataOut.writeUTF(checkedNightModeKey(cmd.nightMode));dataOut.writeUTF(checkedVocalClarityKey(cmd.vocalClarity))
                dataOut.writeBoolean(cmd.spatialAudioEnabled);dataOut.writeBoolean(cmd.headphonesActive);dataOut.writeBoolean(cmd.singStemsActive)
            }
            is AudioCommand.SeekToLive -> {baos.write(TAG_CMD_SEEK_LIVE.toInt());dataOut.writeLong(cmd.requestId)}
            is AudioCommand.PrepareSource -> {
                baos.write(TAG_CMD_PREPARE_SOURCE.toInt())
                dataOut.writeLong(cmd.requestId)
                dataOut.writeUTF(cmd.trackId)
                dataOut.writeUTF(cmd.streamUrl)
                dataOut.writeLong(cmd.expiryEpochMs)
                dataOut.writeFloat(checkedPlaybackRate(cmd.playbackRate))
                writeTransitionHints(dataOut,cmd.transitionHints);dataOut.writeInt(checkedPitchSteps(cmd.pitchSemitones));writeSingReference(dataOut,cmd.singReference)
            }
            is AudioCommand.SetEntryRate -> {checkedQueueCommand(cmd);baos.write(TAG_CMD_SET_ENTRY_RATE.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(cmd.entryId);dataOut.writeFloat(cmd.rate);dataOut.writeInt(checkedPitchSteps(cmd.pitchSemitones))}
            is AudioCommand.PrepareSources -> {
                checkedQueueCommand(cmd);baos.write(TAG_CMD_PREPARE_SOURCES.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeInt(cmd.sources.size)
                for(source in cmd.sources){dataOut.writeUTF(source.entryId);dataOut.writeUTF(source.streamUrl);dataOut.writeLong(source.expiryEpochMs);dataOut.writeFloat(checkedPlaybackRate(source.playbackRate));writeTransitionHints(dataOut,source.transitionHints);dataOut.writeInt(checkedPitchSteps(source.pitchSemitones));writeSingReference(dataOut,source.singReference)}
            }
            is AudioCommand.CancelPendingOperation -> {baos.write(TAG_CMD_CANCEL.toInt());dataOut.writeLong(cmd.requestId)}
            is AudioCommand.LookAhead -> {baos.write(TAG_CMD_LOOK_AHEAD.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(checkedLookAheadSource(cmd.source))}
            is AudioCommand.QueryDiagnostics -> {baos.write(TAG_CMD_DIAGNOSTICS.toInt());dataOut.writeLong(cmd.requestId)}
            is AudioCommand.SetSleepTimer -> {baos.write(TAG_CMD_SLEEP.toInt());dataOut.writeLong(cmd.requestId);writeSleep(dataOut,cmd.plan)}
            is AudioCommand.ProbeMedia -> {baos.write(TAG_CMD_PROBE_MEDIA.toInt());dataOut.writeLong(cmd.requestId);dataOut.writeUTF(cmd.source)}
            is AudioCommand.Shutdown -> {
                baos.write(TAG_CMD_SHUTDOWN.toInt())
                dataOut.writeLong(cmd.requestId)
            }
        }

        dataOut.flush()
        val payload = baos.toByteArray()
        require(payload.size in 1..MAX_FRAME_SIZE){"Audio frame exceeds limit"}
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    fun readCommand(input: DataInputStream): AudioCommand {
        val length = input.readInt()
        if (length <= 0 || length > MAX_FRAME_SIZE) {
            throw IOException("Invalid IPC command frame length: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)

        val bis = ByteArrayInputStream(payload)
        val dataIn = DataInputStream(bis)
        val tag = dataIn.readByte()

        val command=when (tag) {
            TAG_CMD_SING -> AudioCommand.SetSing(dataIn.readLong(),dataIn.readLong(),dataIn.readBoolean()).also{require(it.generation>0)}
            TAG_CMD_SING_SOURCE -> AudioCommand.AcquireSingSource(dataIn.readLong(),dataIn.readUTF(),dataIn.readUTF()).also{require(it.entryId.isNotBlank()&&it.entryId.toByteArray().size<=256&&java.util.UUID.fromString(it.transfer).toString()==it.transfer)}
            TAG_CMD_VISUALIZER -> AudioCommand.SetVisualizer(dataIn.readLong(),dataIn.readLong(),dataIn.readBoolean()).also{require(it.generation>0)}
            TAG_CMD_MUSIC_SESSION -> {
                val id=dataIn.readLong();val sequence=dataIn.readLong()
                val session=if(dataIn.readBoolean()){val size=dataIn.readInt();require(size in 1..60000);val bytes=ByteArray(size);dataIn.readFully(bytes);try{musicSessionFromBytes(bytes)}finally{bytes.fill(0)}}else null
                AudioCommand.MusicSessionUpdate(id,sequence,session)
            }

            TAG_CMD_PATCH_QUEUE -> {
                val request=dataIn.readLong();val revision=dataIn.readLong();val size=dataIn.readInt()
                // Bound the count before allocating; checkedQueueCommand then checks every id.
                require(size in 1..AudioProtocol.MAX_QUEUE_ENTRIES){"Invalid queue size"}
                checkedQueueCommand(AudioCommand.PatchQueue(request,revision,List(size){dataIn.readUTF()},dataIn.readUTF()))
            }
            TAG_CMD_SELECT_ENTRY -> checkedQueueCommand(AudioCommand.SelectEntry(dataIn.readLong(),dataIn.readLong(),dataIn.readUTF(),dataIn.readLong()))
            TAG_CMD_SET_REPEAT -> {val request=dataIn.readLong();val name=dataIn.readUTF();AudioCommand.SetRepeatMode(request,RepeatMode.entries.firstOrNull{it.name==name}?:throw IOException("Unknown repeat mode"))}
            TAG_CMD_STREAMING_POLICY -> {
                val request=dataIn.readLong()
                fun quality()=dataIn.readUTF().let{name->StreamQuality.entries.firstOrNull{it.key==name}?:throw IOException("Unknown stream quality")}
                AudioCommand.SetStreamingPolicy(request,DesktopStreamingPolicy(quality(),quality(),dataIn.readBoolean(),dataIn.readLong()).checked())
            }
            TAG_CMD_LIST_OUTPUT_DEVICES -> AudioCommand.ListOutputDevices(dataIn.readLong())
            TAG_CMD_WATCH_OUTPUT -> AudioCommand.WatchOutput(dataIn.readLong(),dataIn.readLong().also{require(it>0)},dataIn.readBoolean())
            TAG_CMD_OUTPUT_DEVICE -> AudioCommand.SetOutputDevice(dataIn.readLong(),checkedOutputDeviceId(if(dataIn.readBoolean())dataIn.readUTF()else null))
            TAG_CMD_SKIP_ALL_SILENCE -> AudioCommand.SetSkipAllSilence(dataIn.readLong(),dataIn.readBoolean())
            TAG_CMD_SKIP_END_SILENCE -> AudioCommand.SetSkipEndSilence(dataIn.readLong(),dataIn.readBoolean())
            TAG_CMD_SET_BLEND -> {
                val request=dataIn.readLong();val mode=dataIn.readUTF()
                checkedQueueCommand(AudioCommand.SetBlend(request,com.musicglass.desktop.automix.BlendMode.entries.firstOrNull{it.wire==mode}?:throw IOException("Unknown blend mode"),dataIn.readInt(),dataIn.readBoolean()))
            }
            TAG_CMD_SET_CROSSFADE -> checkedQueueCommand(AudioCommand.SetCrossfade(dataIn.readLong(),dataIn.readBoolean(),dataIn.readInt()))
            TAG_CMD_SET_ENTRY_RATE -> checkedQueueCommand(AudioCommand.SetEntryRate(dataIn.readLong(),dataIn.readUTF(),dataIn.readFloat(),checkedPitchSteps(dataIn.readInt())))
            TAG_CMD_HANDSHAKE -> AudioCommand.Handshake(
                requestId = dataIn.readLong(),
                clientBuild = dataIn.readUTF(),
                processNonce = dataIn.readLong()
            )
            TAG_CMD_LOAD_QUEUE -> {
                val reqId = dataIn.readLong()
                val size = dataIn.readInt()
                require(size in 0..5000) { "Invalid queue size" }
                val list = ArrayList<String>(size)
                for (i in 0 until size) list.add(dataIn.readUTF())
                val startIdx = dataIn.readInt()
                val startPos = dataIn.readLong()
                AudioCommand.LoadQueue(reqId, list, startIdx, startPos, dataIn.readLong(), dataIn.readBoolean(), RepeatMode.valueOf(dataIn.readUTF()), dataIn.readBoolean())
            }
            TAG_CMD_SET_PLAYING -> AudioCommand.SetPlaying(
                requestId = dataIn.readLong(),
                isPlaying = dataIn.readBoolean()
            )
            TAG_CMD_SEEK -> AudioCommand.Seek(
                requestId = dataIn.readLong(),
                positionMs = dataIn.readLong(),
                timelineEpoch = dataIn.readLong()
            )
            TAG_CMD_SET_VOLUME -> AudioCommand.SetVolume(
                requestId = dataIn.readLong(),
                volume = dataIn.readFloat()
            )
            TAG_CMD_CANONICAL_DSP -> {
                val request=dataIn.readLong();val enabled=dataIn.readBoolean();val mode=EqMode.entries.getOrNull(dataIn.readInt())?:throw IOException("Invalid equalizer mode")
                val x=dataIn.readInt();val y=dataIn.readInt();val focused=dataIn.readBoolean();val manual=List(7){dataIn.readFloat()};val preset=dataIn.readUTF();val balance=dataIn.readFloat()
                val config=checkedEqualizer(EqualizerConfig(enabled,mode,x,y,focused,manual,preset,balance))
                // Protocol 2.26 (AUDIO-13). A 2.25 frame ends before these; it is an incompatible build, as the handshake says.
                AudioCommand.SetCanonicalDSP(request,config,dataIn.readFloat(),dataIn.readFloat(),dataIn.readBoolean(),
                    nightMode=checkedNightModeKey(dataIn.readUTF()),vocalClarity=checkedVocalClarityKey(dataIn.readUTF()),
                    spatialAudioEnabled=dataIn.readBoolean(),headphonesActive=dataIn.readBoolean(),singStemsActive=dataIn.readBoolean())
            }
            TAG_CMD_SEEK_LIVE -> AudioCommand.SeekToLive(dataIn.readLong())
            TAG_CMD_PREPARE_SOURCE -> AudioCommand.PrepareSource(
                requestId = dataIn.readLong(),
                trackId = dataIn.readUTF(),
                streamUrl = dataIn.readUTF(),
                expiryEpochMs = dataIn.readLong(),
                playbackRate = checkedPlaybackRate(dataIn.readFloat()),
                transitionHints = readTransitionHints(dataIn),
                pitchSemitones = checkedPitchSteps(dataIn.readInt()),
                singReference=readSingReference(dataIn)
            )
            TAG_CMD_PREPARE_SOURCES -> {
                val request=dataIn.readLong();val count=dataIn.readInt()
                require(count in 1..AudioProtocol.MAX_PREPARED_SOURCES){"Invalid source batch size"}
                checkedQueueCommand(AudioCommand.PrepareSources(request,List(count){PreparedSource(dataIn.readUTF(),dataIn.readUTF(),dataIn.readLong(),checkedPlaybackRate(dataIn.readFloat()),readTransitionHints(dataIn),checkedPitchSteps(dataIn.readInt()),readSingReference(dataIn))}))
            }
            TAG_CMD_CANCEL -> AudioCommand.CancelPendingOperation(dataIn.readLong())
            TAG_CMD_LOOK_AHEAD -> AudioCommand.LookAhead(dataIn.readLong(),dataIn.readUTF())
            TAG_CMD_DIAGNOSTICS -> AudioCommand.QueryDiagnostics(dataIn.readLong())
            TAG_CMD_SLEEP -> AudioCommand.SetSleepTimer(dataIn.readLong(),readSleep(dataIn))
            TAG_CMD_PROBE_MEDIA -> AudioCommand.ProbeMedia(dataIn.readLong(),dataIn.readUTF())
            TAG_CMD_SHUTDOWN -> AudioCommand.Shutdown(requestId = dataIn.readLong())
            else -> throw IOException("Unknown command tag: $tag")
        }
        require(dataIn.available()==0){"Trailing bytes in audio command"}
        return command
    }

    // --- Result Serialization ---

    fun writeResult(out: DataOutputStream, res: AudioResult) {
        val baos = ByteArrayOutputStream()
        val dataOut = DataOutputStream(baos)
        baos.write(TAG_RESULT.toInt())
        dataOut.writeLong(res.requestId)
        dataOut.writeBoolean(res.success)
        dataOut.writeLong(res.appliedStateRevision)
        dataOut.writeBoolean(res.error != null)
        if (res.error != null) dataOut.writeUTF(res.error)
        dataOut.writeBoolean(res.details != null)
        if (res.details != null) dataOut.writeUTF(res.details)

        dataOut.flush()
        val payload = baos.toByteArray()
        require(payload.size in 1..MAX_FRAME_SIZE){"Audio frame exceeds limit"}
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    fun readResult(input: DataInputStream): AudioResult {
        val length = input.readInt()
        if (length <= 0 || length > MAX_FRAME_SIZE) {
            throw IOException("Invalid IPC result frame length: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)

        val bis = ByteArrayInputStream(payload)
        val dataIn = DataInputStream(bis)
        val tag = dataIn.readByte()
        if (tag != TAG_RESULT) throw IOException("Expected TAG_RESULT, got $tag")

        val reqId = dataIn.readLong()
        val success = dataIn.readBoolean()
        val rev = dataIn.readLong()
        val hasError = dataIn.readBoolean()
        val err = if (hasError) dataIn.readUTF() else null
        val details = if (dataIn.readBoolean()) dataIn.readUTF() else null
        require(dataIn.available()==0){"Trailing bytes in audio result"}
        return AudioResult(reqId, success, rev, err, details)
    }

    // --- Event Serialization ---

    fun writeEvent(out: DataOutputStream, evt: AudioEvent) {
        val baos = ByteArrayOutputStream()
        val dataOut = DataOutputStream(baos)

        when (evt) {
            is AudioEvent.VisualizerFrame -> {checkedVisualizerFrame(evt);baos.write(TAG_EVT_VISUALIZER.toInt());dataOut.writeLong(evt.sequenceNumber);dataOut.writeLong(evt.timelineEpoch);dataOut.writeLong(evt.generation);evt.levels.forEach(dataOut::writeFloat)}
            is AudioEvent.OutputRoute -> {checkedOutputRoute(evt);baos.write(TAG_EVT_OUTPUT_ROUTE.toInt());dataOut.writeLong(evt.sequenceNumber);dataOut.writeLong(evt.timelineEpoch);dataOut.writeLong(evt.generation);dataOut.writeUTF(evt.endpointId);dataOut.writeBoolean(evt.available);dataOut.writeBoolean(evt.muted);dataOut.writeFloat(evt.volume);dataOut.writeBoolean(evt.interrupted)}
            is AudioEvent.PlaybackStateChanged -> {
                baos.write(TAG_EVT_PLAYBACK_STATE.toInt())
                dataOut.writeLong(evt.sequenceNumber)
                dataOut.writeLong(evt.timelineEpoch)
                dataOut.writeBoolean(evt.isPlaying)
                dataOut.writeBoolean(evt.currentTrackId != null)
                if (evt.currentTrackId != null) dataOut.writeUTF(evt.currentTrackId)
                dataOut.writeLong(evt.positionMs)
            }
            is AudioEvent.ClockAnchor -> {
                baos.write(TAG_EVT_CLOCK_ANCHOR.toInt())
                dataOut.writeLong(evt.sequenceNumber)
                dataOut.writeLong(evt.timelineEpoch)
                dataOut.writeLong(evt.contentPositionMs)
                dataOut.writeLong(evt.monotonicTimestampNanos)
                dataOut.writeInt(evt.sampleRate)
                dataOut.writeLong(evt.samplesRendered)
                dataOut.writeFloat(evt.latencyEstimateMs)
                dataOut.writeFloat(evt.playbackRate)
                dataOut.writeBoolean(evt.currentEntryId != null)
                evt.currentEntryId?.let { dataOut.writeUTF(it) }
                dataOut.writeBoolean(evt.secondaryEntryId != null)
                evt.secondaryEntryId?.let { dataOut.writeUTF(it) }
                dataOut.writeLong(evt.secondaryPositionMs)
                writeSleep(dataOut,evt.sleep)
                dataOut.writeLong(evt.queueRevision)
                dataOut.writeBoolean(evt.presentation!=null)
                evt.presentation?.let{value->checkedPresentation(value);dataOut.writeUTF(value.entryId);dataOut.writeLong(value.positionMs);dataOut.writeFloat(value.playbackRate);dataOut.writeLong(value.cycle);dataOut.writeLong(value.startedAtFrame);dataOut.writeBoolean(value.secondary)}
                val audible=checkedAudibleEntries(evt.audibleEntries);dataOut.writeInt(audible.size)
                audible.forEach{value->dataOut.writeUTF(value.entryId);dataOut.writeLong(value.positionMs);dataOut.writeFloat(value.playbackRate);dataOut.writeLong(value.cycle)}
                dataOut.writeBoolean(evt.lengthEntryId!=null);evt.lengthEntryId?.let{dataOut.writeUTF(it)};dataOut.writeLong(evt.lengthMs.coerceAtLeast(0))
            }
            is AudioEvent.TrackTransition -> {
                baos.write(TAG_EVT_TRANSITION.toInt())
                dataOut.writeLong(evt.sequenceNumber)
                dataOut.writeLong(evt.timelineEpoch)
                dataOut.writeUTF(evt.completedTrackId)
                dataOut.writeUTF(evt.nextTrackId)
                dataOut.writeBoolean(evt.isGapless)
            }
            is AudioEvent.BufferingState -> {
                baos.write(TAG_EVT_BUFFERING.toInt())
                dataOut.writeLong(evt.sequenceNumber)
                dataOut.writeLong(evt.timelineEpoch)
                dataOut.writeBoolean(evt.isBuffering)
                dataOut.writeLong(evt.bufferedPositionMs)
            }
            is AudioEvent.MusicCookiesRotated -> {
                baos.write(TAG_EVT_MUSIC_COOKIES.toInt())
                dataOut.writeUTF(evt.accountScope)
                dataOut.writeLong(evt.sessionSequence)
                dataOut.writeByte(evt.rotation.values.size)
                evt.rotation.values.forEach { (name, value) ->
                    dataOut.writeUTF(name)
                    dataOut.writeUTF(value)
                }
            }
            is AudioEvent.Fault -> {
                baos.write(TAG_EVT_FAULT.toInt())
                dataOut.writeLong(evt.sequenceNumber)
                dataOut.writeLong(evt.timelineEpoch)
                dataOut.writeUTF(evt.errorCode)
                dataOut.writeUTF(evt.message)
                dataOut.writeBoolean(evt.isRecoverable);dataOut.writeBoolean(evt.accountScope!=null);evt.accountScope?.let{checkedAudioScope(it);dataOut.writeUTF(it)};dataOut.writeLong(evt.sessionSequence)
            }
            is AudioEvent.NeedSource -> {
                require(evt.entryId.isNotBlank() && evt.entryId.toByteArray(Charsets.UTF_8).size <= AudioProtocol.MAX_ENTRY_ID_BYTES) { "Invalid queue entry id" }
                baos.write(TAG_EVT_NEED_SOURCE.toInt());dataOut.writeLong(evt.sequenceNumber);dataOut.writeLong(evt.timelineEpoch);dataOut.writeUTF(evt.entryId)
            }
        }

        dataOut.flush()
        val payload = baos.toByteArray()
        require(payload.size in 1..MAX_FRAME_SIZE){"Audio frame exceeds limit"}
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    sealed interface IpcMessage {
        data class Result(val result: AudioResult) : IpcMessage
        data class Event(val event: AudioEvent) : IpcMessage
    }

    fun readMessage(input: DataInputStream): IpcMessage {
        val length = input.readInt()
        if (length <= 0 || length > MAX_FRAME_SIZE) {
            throw IOException("Invalid IPC frame length: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)

        val bis = ByteArrayInputStream(payload)
        val dataIn = DataInputStream(bis)
        val tag = dataIn.readByte()

        val message=if (tag == TAG_RESULT) {
            val reqId = dataIn.readLong()
            val success = dataIn.readBoolean()
            val rev = dataIn.readLong()
            val hasError = dataIn.readBoolean()
            val err = if (hasError) dataIn.readUTF() else null
            IpcMessage.Result(AudioResult(reqId, success, rev, err, if (dataIn.readBoolean()) dataIn.readUTF() else null))
        } else {
            val evt = decodeEventFromStream(tag, dataIn)
            IpcMessage.Event(evt)
        }
        require(dataIn.available()==0){"Trailing bytes in audio message"}
        return message
    }

    fun readEvent(input: DataInputStream): AudioEvent {
        val length = input.readInt()
        if (length <= 0 || length > MAX_FRAME_SIZE) {
            throw IOException("Invalid IPC event frame length: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)

        val bis = ByteArrayInputStream(payload)
        val dataIn = DataInputStream(bis)
        val tag = dataIn.readByte()
        val event=decodeEventFromStream(tag,dataIn)
        require(dataIn.available()==0){"Trailing bytes in audio event"}
        return event
    }

    private fun decodeEventFromStream(tag: Byte, dataIn: DataInputStream): AudioEvent {
        return when (tag) {
            TAG_EVT_VISUALIZER -> checkedVisualizerFrame(AudioEvent.VisualizerFrame(dataIn.readLong(),dataIn.readLong(),dataIn.readLong(),List(24){dataIn.readFloat()}))
            TAG_EVT_OUTPUT_ROUTE -> checkedOutputRoute(AudioEvent.OutputRoute(dataIn.readLong(),dataIn.readLong(),dataIn.readLong(),dataIn.readUTF(),dataIn.readBoolean(),dataIn.readBoolean(),dataIn.readFloat(),dataIn.readBoolean()))
            TAG_EVT_PLAYBACK_STATE -> AudioEvent.PlaybackStateChanged(
                sequenceNumber = dataIn.readLong(),
                timelineEpoch = dataIn.readLong(),
                isPlaying = dataIn.readBoolean(),
                currentTrackId = if (dataIn.readBoolean()) dataIn.readUTF() else null,
                positionMs = dataIn.readLong()
            )
            TAG_EVT_CLOCK_ANCHOR -> AudioEvent.ClockAnchor(
                sequenceNumber = dataIn.readLong(),
                timelineEpoch = dataIn.readLong(),
                contentPositionMs = dataIn.readLong(),
                monotonicTimestampNanos = dataIn.readLong(),
                sampleRate = dataIn.readInt(),
                samplesRendered = dataIn.readLong(),
                latencyEstimateMs = dataIn.readFloat(),
                playbackRate = dataIn.readFloat(),
                currentEntryId = if(dataIn.readBoolean()) dataIn.readUTF() else null,
                secondaryEntryId = if(dataIn.readBoolean()) dataIn.readUTF() else null,
                secondaryPositionMs = dataIn.readLong(),
                sleep=readSleep(dataIn),
                queueRevision = dataIn.readLong(),
                presentation=if(dataIn.readBoolean())checkedPresentation(AudioPresentation(dataIn.readUTF(),dataIn.readLong(),dataIn.readFloat(),dataIn.readLong(),dataIn.readLong(),dataIn.readBoolean()))else null,
                audibleEntries=run{val count=dataIn.readInt();require(count in 0..2);checkedAudibleEntries(List(count){AudibleEntry(dataIn.readUTF(),dataIn.readLong(),dataIn.readFloat(),dataIn.readLong())})},
                lengthEntryId=if(dataIn.readBoolean())dataIn.readUTF() else null,
                lengthMs=dataIn.readLong().also{require(it>=0){"Negative length"}}
            )
            TAG_EVT_TRANSITION -> AudioEvent.TrackTransition(
                sequenceNumber = dataIn.readLong(),
                timelineEpoch = dataIn.readLong(),
                completedTrackId = dataIn.readUTF(),
                nextTrackId = dataIn.readUTF(),
                isGapless = dataIn.readBoolean()
            )
            TAG_EVT_BUFFERING -> AudioEvent.BufferingState(
                sequenceNumber = dataIn.readLong(),
                timelineEpoch = dataIn.readLong(),
                isBuffering = dataIn.readBoolean(),
                bufferedPositionMs = dataIn.readLong()
            )
            TAG_EVT_MUSIC_COOKIES -> {
                val scope = dataIn.readUTF()
                val session = dataIn.readLong()
                val count = dataIn.readUnsignedByte()
                require(count in 1..MusicCookieRotation.maxCount)
                val values = buildMap {
                    repeat(count) {
                        val name = dataIn.readUTF()
                        val value = dataIn.readUTF()
                        require(put(name, value) == null) { "Duplicate Music cookie name" }
                    }
                }
                AudioEvent.MusicCookiesRotated(scope, session, MusicCookieRotation(values))
            }
            TAG_EVT_FAULT -> AudioEvent.Fault(
                sequenceNumber = dataIn.readLong(),
                timelineEpoch = dataIn.readLong(),
                errorCode = dataIn.readUTF(),
                message = dataIn.readUTF(),
                isRecoverable = dataIn.readBoolean(),
                accountScope=if(dataIn.readBoolean())checkedAudioScope(dataIn.readUTF())else null,
                sessionSequence=dataIn.readLong()
            )
            TAG_EVT_NEED_SOURCE -> AudioEvent.NeedSource(dataIn.readLong(), dataIn.readLong(), dataIn.readUTF().also {
                require(it.isNotBlank() && it.toByteArray(Charsets.UTF_8).size <= AudioProtocol.MAX_ENTRY_ID_BYTES) { "Invalid queue entry id" } })
            else -> throw IOException("Unknown event tag: $tag")
        }
    }
}
