package com.musicglass.desktop
internal fun libraryFixtureVideoId(n:Int)="fx%09d".format(n)
private fun libraryFixtureRow(n:Int)="""{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Row $n","navigationEndpoint":{"watchEndpoint":{"videoId":"${libraryFixtureVideoId(n)}","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_ATV"}}}}}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Fixture Artist"}]}}}],"playlistItemData":{"videoId":"${libraryFixtureVideoId(n)}","playlistSetVideoId":"row-set-$n"}}}"""
/** A collection page holding rows [numbers], followed by the page [next] names (none when null). */
internal fun libraryFixtureCollectionPage(numbers:Iterable<Int>,next:String?=null)=
    """{"continuationContents":{"musicPlaylistShelfContinuation":{"contents":[${numbers.joinToString(",",transform=::libraryFixtureRow)}],"continuations":[${next?.let {"""{"nextContinuationData":{"continuation":"$it"}}"""}.orEmpty()}]}}}"""
