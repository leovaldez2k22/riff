package com.musicglass.desktop

import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder

/** Each test owns its database; never read or modify the person's Riff library. */
internal class DesktopHostTestFixture : ExternalResource() {
    private val temporary = TemporaryFolder()
    private val hosts = mutableListOf<DesktopHost>()
    public override fun before() { temporary.create() }
    /** A host on a new folder, or on [directory] to start again where a closed host left off (Task 3.5). */
    fun create(
        directory: java.io.File = temporary.newFolder(),
        catalogGateway: (suspend (DesktopCommand.BrowseProvider) -> DesktopCatalogPage)? = null,
        enableDataLayer:Boolean=false,
        decoder:PcmDecoderFactory=TestDecoderFactory
    ): DesktopHost {
        val entries=FixtureTracks.all.map{QueueEntry(song=it)}
        return DesktopHost(audioBridge=testAudioBridge(directory,decoder),directory=directory,
            executor=java.util.concurrent.Executor{it.run()},
            audioExecutor=java.util.concurrent.Executor{it.run()},
            lyricsLookup=LocalOnlyTestLyricsLookup,initialState=HostSnapshot(searchSuggestionsEnabled=false,currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries,libraryTracks=FixtureTracks.all),
            describeSource={key,_->DurableAudioSource.Provider(key)},
            enableDataLayer=enableDataLayer, catalogGateway=catalogGateway?:{DesktopCatalogPage(emptyList(),null)}, searchProvider={emptyList()}).also{hosts+=it}
    }
    public override fun after() {
        try { hosts.forEach { it.close() } }
        finally { temporary.delete() }
    }
}