package com.musicglass.desktop
import kotlin.math.*
import kotlin.test.*
class SingParityTest {
 @Test fun desktopFramesMasksAndInverseMatchUnchangedAndroidReference(){
  val input=FloatArray(44100*2){i->(.3*sin((i/2)*.37)+.1*cos((i/2)*1.83)*(if(i%2==0)1 else -1)).toFloat()}
  val desktop=FloatList();val android=com.musicglass.desktop.androidreference.FloatList();var desktopMagnitudes:FloatArray?=null;var androidMagnitudes:FloatArray?=null
  fun mask(values:FloatArray)=FloatArray(values.size){i->.2f+(i%1024)/2048f}
  val d=SingSeparator({values->desktopMagnitudes=values.copyOf();mask(values)}){pcm,n->repeat(n){desktop.add(pcm[it])}}
  val a=com.musicglass.desktop.androidreference.SingSeparator({values->androidMagnitudes=values.copyOf();mask(values)}){pcm,n->repeat(n){android.add(pcm[it])}}
  input.asList().chunked(7778).forEach{piece->val pcm=piece.toFloatArray();d.feed(pcm);a.feed(pcm)};d.finish();a.finish()
  val actual=desktop.toArray();val expected=android.toArray();assertEquals(expected.size,actual.size)
  assertTrue(actual.indices.maxOf{abs(actual[it]-expected[it])}<1e-6f)
  val dm=checkNotNull(desktopMagnitudes);val am=checkNotNull(androidMagnitudes);assertTrue(dm.indices.maxOf{abs(dm[it]-am[it])}<1e-5f)
 }
}
