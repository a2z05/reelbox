package app.reelbox

/* Short lines for empty screens and toasts. Dry, never at the user's expense. */
object Fun {
    val FEED_EMPTY = listOf(
        "Your camera roll is holding out on you.",
        "Everything plays offline. Add a video to begin.",
        "Nothing to play yet. The videos are still in your gallery.",
        "An empty feed. Add a few videos and it fills itself.",
    )
    val LIKED_EMPTY = listOf(
        "No likes yet. Double-tap something you would rewatch.",
        "Double-tap a video to like it. Everything stays on this phone.",
        "Nothing liked yet. Your thumbs have been resting.",
    )
    val COLLECTION_EMPTY = listOf(
        "This collection is empty.",
        "Nothing in here yet. Add videos from a video's menu.",
    )
    const val LIBRARY_EMPTY = "Nothing here yet. Choose videos from your phone."
    val NO_MATCH = listOf(
        "No videos match. Loosen a filter.",
        "Nothing fits those filters.",
    )
    const val EGG_SEARCH = "You found the hidden line. Now go watch your videos."
}
