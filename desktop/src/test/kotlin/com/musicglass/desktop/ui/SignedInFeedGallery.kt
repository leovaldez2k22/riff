package com.musicglass.desktop
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
internal object SignedInFeedGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf("AccountHome","AccountPodcasts","ExpiredHome","CachedHome").map{name->
    OffscreenGallery.renderScreen(name,size,1f){RiffTheme(true){
        val private=name.startsWith("Account")
        val feed=PageState.Ready(listOf(feedUiShelf(if(private)"Your recommendations"else"Public recommendations")),cached=!private)
        if(name=="AccountPodcasts")PodcastsStage(feed,{},personalized=true)
        else Column{if(name=="ExpiredHome")SessionExpiredBanner(SessionProblem.Refused,{})
            HomeStage(HomeScreenState(feed,emptyList(),null,emptyList(),true,emptyList()),{},null)}
    }}
 }}
}
