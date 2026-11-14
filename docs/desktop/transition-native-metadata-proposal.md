# R2.30 native metadata proposal and owner decision

**Approved by the owner and applied, 14 November 2026.** The owner chose “Approve the metadata-only native change (recommended)”. The exact proposal below records the scope; native metadata verification now passes.

## Exact approved change

In `Java_com_musicglass_desktop_NativeAudio_decoderTags`, return four metadata slots rather than three, and append FFmpeg's existing `track` tag. Preserve title, artist and album at indices 0–2 and their existing format/stream fallback, UTF-8 validation and 16,384-character limit:

```diff
-    auto d=decoder(e,id);if(!d)return nullptr;jobjectArray result=e->NewObjectArray(3,e->FindClass("java/lang/String"),nullptr);
-    const char* keys[]={"title","artist","album"};for(int i=0;i<3;i++){
+    auto d=decoder(e,id);if(!d)return nullptr;jobjectArray result=e->NewObjectArray(4,e->FindClass("java/lang/String"),nullptr);
+    const char* keys[]={"title","artist","album","track"};for(int i=0;i<4;i++){
```

The Kotlin reader tolerates a three-slot result. It accepts only a reported integer 1–1,000,000 before a `/` total (for example `07/12` becomes 7); it never infers a track number from the queue. The library scanner, durable metadata, session, worker protocol and album-order checks carry that optional value. Provider album indices are separately restricted to actual album pages.

## Why this is needed

R2.30 requires actual track numbers to reach album-order checks. The previous native reader exposed no track tag, so local recordings could not supply this production fact. Kotlin fake-probe coverage alone does not meet that requirement. Extending this reader reuses the existing pinned FFmpeg and JNI bridge, with no new host, library or parser.

## Verification plan at approval

Rebuild the existing native bridge offline. Add decode-only tagged-file cases for missing, valid, `07/12`, malformed and out-of-range tags, retaining exact title/artist/album checks and zero live native handles. Verify the reported decoder number survives a subsequent host hint refresh that lacks a number, and still controls the consecutive-album guard. Run nativeCodecTest, focused transition/data tests and the desktop lane again; update the implementation ledger and rule-9 documents, then commit locally. No app window, PCM output, credentials, provider/account operation or native endpoint task is included. R1.13 remains held.

## Gate

Automatic approval review rejected the original command because this C++ edit needs separate native-change approval. The rejected command did not execute. All independent Kotlin/data work and headless checks were finished first; the owner subsequently approved this concrete extension. The final post-approval lane passes; R2.30 is complete headlessly, with local commit reported in the completion response.

## Verification results

Native rebuild and all 13 decode-only codec tests pass, including seven tag variants and actual probe/mixer album-order facts surviving an unknown refresh. Source and DLL hashes and all receipts are in [transition integration status](transition-integration-status.md). Focused coverage is 359 cases / 69 suites, zero failures/skips. No native audio/background/endpoint task, sound, window, account, new host/library or download. Final post-approval desktop lane PASS_LOCAL: 1,147 tests / 229 suites, zero failures/skips; compile/unit/provider-jvm PASS. The implementation ledger records the receipts; the completion response supplies the local commit.
