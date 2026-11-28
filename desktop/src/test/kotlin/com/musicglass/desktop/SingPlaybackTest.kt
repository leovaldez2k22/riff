package com.musicglass.desktop
import java.nio.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.math.abs
import kotlin.test.*
class SingPlaybackTest {
 @get:Rule val folder=TemporaryFolder()
 private fun original()=object:PcmDecoder{
  override val durationMs=10000L;var frame=0L;var closed=false
  override fun read(target:FloatArray,frames:Int):Int{repeat(frames){f->repeat(2){c->target[f*2+c]=(frame+f)%100/32768f}};frame+=frames;return frames}
  override fun seek(frame:Long):Long{this.frame=frame;return frame};override fun close(){closed=true}
 }
 private fun store():SingStore=SingStore(folder.newFolder(),keepFree=0).also{store->assertTrue(store.put("song",48000,2,"a".repeat(64)){out->val bytes=ByteBuffer.allocate(48000*4).order(ByteOrder.LITTLE_ENDIAN);repeat(48000){f->bytes.putShort((10000+f%100).toShort());bytes.putShort((10001+f%100).toShort())};out.write(bytes.array());48000L})}
 @Test fun enabledInstrumentalStartsAtTheExactSeekPositionAndFallsBackPastItsEnd(){
  val store=store();SingPcmDecoder(original(),store,"song",{true}).use{decoder->
   assertEquals(24000L,decoder.seek(24000));val pcm=FloatArray(200);assertEquals(100,decoder.read(pcm,100));assertEquals(10000/32768f,pcm[0]);assertEquals(10001/32768f,pcm[1]);assertEquals(10099/32768f,pcm[198])
   decoder.seek(60000);decoder.read(pcm,100);assertEquals(0f,pcm[0]);assertEquals(99/32768f,pcm[198])
  }
 }
 @Test fun bothSwitchDirectionsKeepContentPositionWithinOneDecodedBufferAndGlide30ms(){
  val source=original();var on=false;SingPcmDecoder(source,store(),"song",{on}).use{decoder->
   val pcm=FloatArray(4000);decoder.seek(24000);decoder.read(pcm,100);assertEquals(24100L,source.frame)
   on=true;decoder.read(pcm,2000);assertEquals(26100L,source.frame);assertTrue(pcm[0]<.001f);assertEquals(10099/32768f,pcm[3998],1e-6f)
   on=false;decoder.read(pcm,2000);assertEquals(28100L,source.frame);assertTrue(pcm[0]>.30f);assertEquals(99/32768f,pcm[3998],1e-6f)
   decoder.read(pcm,100);assertEquals(28200L,source.frame);assertEquals(0f,pcm[0]);assertEquals(99/32768f,pcm[198])
  }
  assertTrue(source.closed)
 }
 @Test fun bufferedDeckUsesInstrumentalAndSeeksBackToOriginalWithoutPositionDrift(){
  var on=true;val store=store()
  val deck=BufferedAudioDeck("fake",PcmDecoderFactory{SingPcmDecoder(original(),store,"song",{on})})
  try{
   assertEquals(10000L,deck.durationMs);assertEquals(24000L,deck.seekTo(24000));val pcm=FloatArray(200);assertEquals(100,deck.readInto(pcm,100));assertEquals(10000/32768f,pcm[0]);assertEquals(24100L,deck.contentFrame)
   on=false;assertEquals(24100L,deck.seekTo(24100));assertEquals(100,deck.readInto(pcm,100));assertEquals(0f,pcm[0]);assertEquals(24200L,deck.contentFrame)
  }finally{deck.close();assertTrue(deck.awaitTermination(5000))}
 }
 @Test fun missingDamagedAndMismatchedCacheLeaveTheOriginalUntouched(){
  for(key in listOf("missing","broken")){
   val store=store();if(key=="broken")store.file(key).writeBytes(ByteArray(88))
   SingPcmDecoder(original(),store,key,{true}).use{d->val pcm=FloatArray(200);d.seek(1234);d.read(pcm,100);assertEquals(34/32768f,pcm[0]);assertEquals(33/32768f,pcm[198])}
  }
 }
}
