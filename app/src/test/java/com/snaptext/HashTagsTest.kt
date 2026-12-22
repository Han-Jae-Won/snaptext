package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class HashTagsTest {
    @Test
    fun keepsOnlyTags() {
        assertEquals("#a #사과 #bee", HashTags.join("#a #사과 #bee 안녕하세요.\n홍길동입니다.\n여기는 광주입니다."))
    }

    @Test
    fun noTagsGivesEmpty() {
        assertEquals("", HashTags.join("안녕하세요.\n홍길동입니다."))
        assertEquals("", HashTags.join(""))
        assertEquals("", HashTags.join("끝 #"))
    }

    @Test
    fun findsTagsAnywhereAndDropsPunctuationAndRepeats() {
        assertEquals(
            listOf("#광주", "#봄_여행", "#2026", "#맛집"),
            HashTags.extract("여기는 #광주, 그리고 (#봄_여행)\n#2026! #광주 #맛집."),
        )
    }

    @Test
    fun toleratesOcrSpacingAndLookAlikes() {
        assertEquals("#a #사과 #bee", HashTags.join("#a # 사과 ＃bee"))
        assertEquals("#a #사과 #bee", HashTags.join("#a#사과#bee"))
        assertEquals("#사과", HashTags.join("안녕#사과"))
        assertEquals("#사과", HashTags.join("#\n#사과"))
    }

    @Test
    fun skipsHashesThatAreNotTags() {
        assertEquals("", HashTags.join("C# 언어, https://a.com/page#top &#39; ## 제목, # 5"))
    }
}
