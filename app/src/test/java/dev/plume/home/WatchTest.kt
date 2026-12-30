package dev.plume.home

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchTest {
    private fun prog(title: String, pkg: String, image: String? = "img/$title", intent: String? = "open/$title") =
        Prog(title, "", 0, image, intent, pkg)

    private fun source(key: String, kind: ShowRows.Kind = ShowRows.Kind.OTHER) = ShowRows.Source(key, "Title $key", kind)

    /** Newest first: the first row gets the highest sort key. */
    private fun rows(vararg p: Prog) = p.mapIndexed { i, it -> (100L - i) to it }

    @Test fun sourcesAreOrderedWatchNextThenContinueThenOtherAndEmptyOnesAreLeftOut() {
        val cards = splitCards(listOf(
            source("plex", ShowRows.Kind.OTHER) to rows(prog("p1", "plex")),
            source("empty", ShowRows.Kind.CONTINUE) to emptyList(),
            source("stremio", ShowRows.Kind.CONTINUE) to rows(prog("s1", "stremio")),
            source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix")),
        ), emptySet(), null)
        assertEquals(listOf("watchnext", "stremio", "plex"), cards.sources.map { it.key })
        assertEquals(listOf("Title watchnext", "Title stremio", "Title plex"), cards.sources.map { it.title })
        assertEquals("watchnext", cards.current?.key)
        assertEquals(listOf("w1"), cards.list.map { it.title })
    }

    @Test fun theSavedSourceIsOnShowUnlessItIsGone() {
        val sources = listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix")),
            source("plex") to rows(prog("p1", "plex")))
        assertEquals("plex", splitCards(sources, emptySet(), "plex").current?.key)
        assertEquals("Title plex", splitCards(sources, emptySet(), "plex").current?.title)
        assertEquals("watchnext", splitCards(sources, emptySet(), "gone").current?.key)
    }

    @Test fun turnedOffAppsAndRepeatsAreLeftOut() {
        val cards = splitCards(listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(
            prog("a", "netflix"), prog("b", "off.app"), prog("a again", "netflix", intent = "open/a"),
            prog("c", "netflix", intent = null), prog("c", "disney", intent = null),
        )), setOf("off.app"), null)
        assertEquals(listOf("a", "c"), cards.list.map { it.title })
    }

    @Test fun eachAppGetsThreePlacesUpFrontAndARowHoldsTwentyCards() {
        val many = (1..25).map { prog("n$it", "netflix") } + prog("d1", "disney")
        val cards = splitCards(listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(*many.toTypedArray())), emptySet(), null)
        assertEquals(20, cards.list.size)
        assertEquals(listOf("n1", "n2", "n3", "d1", "n4"), cards.list.take(5).map { it.title })
    }

    @Test fun watchNextIsLeftOutWhenAllItsAppsAreOff() {
        val cards = splitCards(listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix")),
            source("plex") to rows(prog("p1", "plex"))), setOf("netflix"), null)
        assertEquals(listOf("plex"), cards.sources.map { it.key })
    }

    @Test fun anAppTurnedOffForWatchNextKeepsItsChannelsInSplitRows() {
        // #326: From apps is about Watch Next; a channel has its own switch.
        val sources = listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix"), prog("w2", "plex")),
            source("stremio", ShowRows.Kind.CONTINUE) to rows(prog("s1", "stremio")),
            source("plex") to rows(prog("p1", "plex"), prog("p2", "plex")))
        val off = setOf("plex", "stremio")
        assertEquals(listOf("watchnext", "stremio", "plex"), splitCards(sources, off, null).sources.map { it.key })
        assertEquals(listOf("w1"), splitCards(sources, off, null).list.map { it.title })
        assertEquals(listOf("s1"), splitCards(sources, off, "stremio").list.map { it.title })
        assertEquals(listOf("p1", "p2"), splitCards(sources, off, "plex").list.map { it.title })
    }

    @Test fun anAppTurnedOffForWatchNextKeepsItsChannelsInTheMixedRow() {
        val watchNext = rows(prog("w1", "netflix"), prog("same", "plex"), prog("w2", "plex"))
        val channel = listOf(50L to prog("same", "plex"), 40L to prog("p1", "plex"))
        assertEquals(listOf("w1", "same", "w2", "p1"), mixedCards(watchNext, channel, emptySet()).map { it.title })
        // The show that is also in Watch Next stays: the channel lists it too.
        assertEquals(listOf("w1", "same", "p1"), mixedCards(watchNext, channel, setOf("plex")).map { it.title })
    }

    @Test fun theFirstFourPostersOfTheOtherSourcesLoadAheadUpToEight() {
        fun four(key: String) = source(key) to rows(*(1..6).map { prog("$key$it", key) }.toTypedArray())
        val cards = splitCards(listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix")), four("x"), four("y"), four("z")), emptySet(), null)
        assertEquals(listOf("img/x1", "img/x2", "img/x3", "img/x4", "img/y1", "img/y2", "img/y3", "img/y4"), cards.ahead)
    }

    @Test fun postersWithoutAnImageAreSkippedAhead() {
        val cards = splitCards(listOf(source("watchnext", ShowRows.Kind.WATCH_NEXT) to rows(prog("w1", "netflix")),
            source("x") to rows(prog("x1", "x", image = null), prog("x2", "x"))), emptySet(), null)
        assertEquals(listOf("img/x2"), cards.ahead)
    }

    @Test fun appCardsGroupsByPackageAndRespectsOffAndDeduplicates() {
        val watchNext = listOf(
            90L to prog("n1", "netflix"),
            80L to prog("p1", "plex"),
            70L to prog("n2", "netflix"),
            60L to Prog("no-pkg", "", 0, "img/no", "open/no", null),
        )
        val channels = listOf(
            85L to prog("n1 dup", "netflix", intent = "open/n1"),
            75L to prog("s1", "stremio"),
            65L to prog("p2", "plex"),
        )
        val grouped = appCards(watchNext, channels, off = setOf("plex"))
        assertEquals(listOf("n1", "n2"), grouped["netflix"]?.map { it.title })
        assertEquals(listOf("s1"), grouped["stremio"]?.map { it.title })
        assertEquals(listOf("p2"), grouped["plex"]?.map { it.title }) // channel survives even when Watch Next is off
        assertEquals(null, grouped["missing"])
    }

    @Test fun appCardsKeepsFullPerAppListWithoutMixedRowCap() {
        val netflix = (1..25).map { (100L - it) to prog("n$it", "netflix") }
        val stremio = (1..5).map { (50L - it) to prog("s$it", "stremio") }
        val grouped = appCards(netflix, stremio, emptySet())
        assertEquals(ROW_CARDS, grouped["netflix"]?.size)
        assertEquals(listOf("s1", "s2", "s3", "s4", "s5"), grouped["stremio"]?.map { it.title })
    }

    @Test fun appCardsPutsContinueWatchingAheadOfPreviewSuggestions() {
        val channels = listOf(
            999L to Prog("Suggestion", "", 0, "img/s", "open/s", "youtube", continueWatching = false, channel = "Recommended"),
            100L to Prog("Resume", "", 40, "img/r", "open/r", "youtube", continueWatching = true),
        )
        val grouped = appCards(emptyList(), channels, emptySet())
        assertEquals(listOf("Resume", "Suggestion"), grouped["youtube"]?.map { it.title })
    }

    @Test fun channelRankAndYoutubeFilterMatchCaenOS() {
        assertEquals(0, channelRank("Continue Watching"))
        assertEquals(1, channelRank("Subscriptions"))
        assertEquals(1, channelRank("Any", "https://youtube.com/feed/subscriptions"))
        assertEquals(2, channelRank("On Deck"))
        assertEquals(3, channelRank("Trending"))
        assertEquals(true, isYoutubeMusicTopic("com.google.android.youtube.tv", "https://youtube.com/topic/music"))
        assertEquals(false, isYoutubeMusicTopic("com.google.android.youtube.tv", "https://youtube.com/feed/subscriptions"))
        assertEquals(false, isYoutubeMusicTopic("com.netflix.ninja", "https://example.com/topic/music"))
    }

    @Test fun programSubtitleFallsBackToEpisodeTitleAndDescription() {
        assertEquals("S1 E2 - 12m left", programSubtitle("S1 E2", "Pilot", "Desc", "12m left", "Show"))
        assertEquals("Pilot - 12m left", programSubtitle(null, "Pilot", "Desc", "12m left", "Show"))
        assertEquals("Desc", programSubtitle(null, "Show", "Desc", null, "Show"))
        assertEquals("", programSubtitle(null, "Show", "Show", null, "Show"))
    }
}
