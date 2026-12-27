package com.musicglass.desktop

import java.io.File
import java.nio.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.math.*
import kotlin.test.*

class SingStoreTest {
 @get:Rule val folder=TemporaryFolder()
 private fun keep(store:SingStore,id:String,frames:Int=5000,channels:Int=2,rate:Int=44100)=store.put(id,rate,channels,"a".repeat(64)){out->
  val bytes=ByteBuffer.allocate(frames*channels*2).order(ByteOrder.LITTLE_ENDIAN)
  repeat(frames){f->repeat(channels){c->bytes.putShort((f%1000+c).toShort())}};out.write(bytes.array());frames.toLong()
 }
 @Test fun androidKeptInstrumentalsReadBackAndBrokenFilesAreRemoved(){
  val store=SingStore(folder.newFolder(),keepFree=0);assertTrue(keep(store,"yt:abc"))
  store.open("yt:abc")!!.use{track->assertEquals(44100,track.rate);assertEquals(2,track.channels);assertEquals(5000L,track.frames);val pcm=FloatArray(2);assertEquals(1,track.read(pcm,1234,1));assertEquals(235/32768f,pcm[1])}
  assertNull(store.open("yt:other"));store.file("bad").writeBytes(ByteArray(40));assertNull(store.open("bad"));assertFalse(store.file("bad").exists())
 }
 @Test fun anyDamagedHeaderOrPcmIsIgnoredIncludingSameLengthCorruption(){
  val store=SingStore(folder.newFolder(),keepFree=0)
  for(offset in listOf(0L,8L,24L,88L,300L)){
   assertTrue(keep(store,"bad"));java.io.RandomAccessFile(store.file("bad"),"rw").use{f->f.seek(offset);val old=f.read();f.seek(offset);f.write(old xor 1)}
   assertNull(store.open("bad"));assertFalse(store.file("bad").exists());assertTrue(keep(store,"bad"));store.open("bad")!!.close()
  }
 }
 @Test fun noCapEvictsOldestOnlyUnderTheAndroidFreeSpaceFloor(){
  var free=10L shl 30;val store=SingStore(folder.newFolder(),free={free})
  for((i,id) in listOf("a","b","c").withIndex()){assertTrue(keep(store,id));store.file(id).setLastModified(1000000L+i*1000)}
  assertTrue(listOf("a","b","c").all(store::has));free=1L shl 30;assertTrue(keep(store,"d"));assertTrue(store.has("d"));assertFalse(listOf("a","b","c").any(store::has));store.clear();assertEquals(0L,store.size())
 }
 @Test fun partialAndFailedWritesNeverBecomePlayable(){
  val directory=folder.newFolder();val store=SingStore(directory,keepFree=0)
  assertFails{store.put("bad",48000,2,"a".repeat(64)){it.write(ByteArray(4));throw java.io.IOException("fixture")}}
  assertFalse(store.put("empty",48000,2,"a".repeat(64)){0})
  assertFails{store.put("short",48000,2,"a".repeat(64)){it.write(ByteArray(4));500}}
  assertTrue(directory.listFiles()!!.isEmpty())
 }
 /** The file the owner publishes is this one; a changed model needs its new size and SHA-256 in the app. */
 @Test fun theModelIsVerifiedAndASingleChangedByteIsRefusedBeforeOpeningOnnx(){
  val model=projectSingModel();assertEquals(SING_MODEL_SIZE,model.length());assertEquals(model,verifiedSingModel(model))
  assertNull(SingModel::class.java.getResource("/sing/spleeter-2stems.onnx"),"the model must not be in the installer");assertTrue(SING_MODEL_URL.startsWith("https://github.com/"))
  val bad=File(folder.newFolder(),"damaged.onnx");model.copyTo(bad)
  java.io.RandomAccessFile(bad,"rw").use{f->f.seek(100);val value=f.read();f.seek(100);f.write(value xor 1)}
  assertFailsWith<IllegalStateException>{SingModel(bad)}
 }
 @Test fun androidMonoChainRetainsItsToneAndLength(){
  val rate=48000;val n=rate*5;val song=ShortArray(n){(8000*sin(2*PI*440*it/rate)).toInt().toShort()};val out=FloatList()
  val chain=SingChain({FloatArray(it.size){1f}},rate,1){pcm,k->repeat(k){out.add(pcm[it])}}
  song.toList().chunked(4096).forEach{chain.feed(it.toShortArray(),it.size)};chain.finish();val result=out.toArray();assertTrue(abs(n-result.size)<=3)
  var worst=0.0;for(i in rate/10 until n-rate/10)worst=maxOf(worst,abs(result[i]*32768-song[i]).toDouble());assertTrue(worst<40,"difference $worst")
 }
 private fun decoder(channels:Int=2)=PcmDecoderFactory{object:PcmDecoder{
  override val durationMs=1000L;override val sourceChannelCount=channels;var frame=0
  override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames,48000-frame);for(i in 0 until n*2)target[i]=.2f;frame+=n;return n}
  override fun seek(frame:Long):Long{this.frame=frame.toInt();return frame};override fun close(){}
 }}
 @Test fun completeFilePreparesAndDamagedInstrumentalIsPreparedAgain(){
  val source=folder.newFile().apply{writeText("fake-encoded-test-input")};val store=SingStore(folder.newFolder(),keepFree=0);val progress=mutableListOf<Float>()
  assertTrue(prepareSing(source,"song",store,{FloatArray(it.size){1f}},decoder(),progress::add));assertEquals(1f,progress.last());assertTrue(store.has("song"))
  java.io.RandomAccessFile(store.file("song"),"rw").use{it.seek(100);it.write(0x7f)};assertFalse(store.has("song"));assertTrue(prepareSing(source,"song",store,{FloatArray(it.size){1f}},decoder()));assertTrue(store.has("song"))
 }
 @Test fun multichannelInputIsRefusedAndCancellationLeavesNoPart(){
  val source=folder.newFile().apply{writeText("fake-encoded-test-input")};val directory=folder.newFolder();val store=SingStore(directory,keepFree=0)
  assertFailsWith<IllegalArgumentException>{prepareSing(source,"surround",store,{it},decoder(6))}
  var calls=0;assertFailsWith<InterruptedException>{prepareSing(source,"cancel",store,{FloatArray(it.size){1f}},decoder(),checkpoint={if(++calls>4)throw InterruptedException("fixture")})};assertTrue(directory.listFiles().orEmpty().isEmpty())
 }
 @Test fun onlyOnePreparationOwnsTheModelAndCancelReleasesTheSource(){
  val source=folder.newFile().apply{writeText("fake-encoded-test-input")};val entered=CountDownLatch(1);val released=CountDownLatch(1);val modelClosed=CountDownLatch(1)
  val store=SingStore(folder.newFolder(),keepFree=0)
  // Normal priority: the lowest one was starved on a loaded machine (25 November 2026); this tests ownership, not scheduling.
  DesktopSingWork({store},{object:SingInference{override fun mask(magnitudes:FloatArray):FloatArray{entered.countDown();CountDownLatch(1).await();return magnitudes};override fun close(){modelClosed.countDown()}}},decoder(),Thread.NORM_PRIORITY).use{work->
   assertTrue(work.start("first"){SingInput(source){released.countDown()}});assertTrue(entered.await(5,TimeUnit.SECONDS));assertFalse(work.start("second"){SingInput(source)});work.cancel();assertTrue(released.await(5,TimeUnit.SECONDS));assertTrue(modelClosed.await(5,TimeUnit.SECONDS));assertNull(work.state.value);assertFalse(store.has("first"))
  }
 }
}
