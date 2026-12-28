package page.nostos.shared.lookup

import page.nostos.shared.repository.ReadingStatus

/**
 * Pure-Kotlin state machine for lookup mode: "looking something up must never
 * move my place in a book". While a lookup is active, readers gate every
 * progress write, so nothing reaches the outbox or the server. The person can
 * return to the saved place, commit the new place explicitly, or reopen a
 * finished book with confirmation.
 */
enum class LookupIntent {
    /** A note, highlight, citation, search result or annotation opened the book. */
    Lookup,

    /** A normal open, or an edition switch that was not in lookup mode. */
    Continue,
}

enum class LookupMedia {
    Epub,
    Pdf,
    Audiobook,
}

enum class LookupEntryStatus {
    /** The book has a saved place to return to. */
    Started,

    /** An unstarted book opened from a note; there is no place to return to. */
    NotStarted,

    /** The edition or another edition of its work is finished. */
    Finished,
}

enum class LookupJump {
    Toc,
    InternalLink,
    PageJump,
    Search,
    Note,
    Highlight,
}

enum class LookupPageTurn {
    Next,
    Previous,
}

/** The place a lookup must preserve and return to. */
data class LookupPlace(
    val locator: String = "",
    val percent: Double = 0.0,
    val positionSeconds: Double? = null,
) {
    val isPresent: Boolean
        get() = locator.isNotBlank() || (positionSeconds ?: 0.0) > 0.0

    /** Whether [other] is the same place, with audio compared in seconds. */
    fun matches(other: LookupPlace?): Boolean {
        if (other == null) return false
        val mine = positionSeconds
        val theirs = other.positionSeconds
        if (mine != null && theirs != null) {
            return kotlin.math.abs(mine - theirs) < 0.05
        }
        return locator.isNotBlank() && locator == other.locator
    }
}

/** The inputs known when a book or player opens. */
data class LookupOpenRequest(
    val media: LookupMedia,
    val intent: LookupIntent = LookupIntent.Continue,
    val savedPlace: LookupPlace? = null,
    val editionFinished: Boolean = false,
    val workFinished: Boolean = false,
    val fromLookupEdition: Boolean = false,
    val fromReadAlongDetached: Boolean = false,
)

data class ActiveLookup(
    val status: LookupEntryStatus,
    val media: LookupMedia,
    val savedPlace: LookupPlace? = null,
    val fromReadAlongDetached: Boolean = false,
    val emphasized: Boolean = false,
    val turnDirection: LookupPageTurn? = null,
    val consecutiveTurns: Int = 0,
    val activePlaybackMillis: Long = 0,
) {
    val hasSavedPlace: Boolean
        get() = status == LookupEntryStatus.Started && savedPlace != null
}

/** The temporary "Place moved / Undo" state after committing a lookup place. */
data class PlaceMovedUndo(
    val previousPlace: LookupPlace?,
    val readingStatus: ReadingStatus? = null,
    val finishedAtMillis: Long? = null,
    val reopenPending: Boolean = false,
)

data class LookupState(
    val active: ActiveLookup? = null,
    val moveUndo: PlaceMovedUndo? = null,
    val readAgainConfirmPending: Boolean = false,
    val resumeOfferVisible: Boolean = false,
) {
    val isActive: Boolean
        get() = active != null

    val emphasizesReadFromHere: Boolean
        get() = active?.emphasized == true
}

/** The outcome a ViewModel or Activity executes after a lookup action. */
sealed interface LookupEffect {
    data object None : LookupEffect

    /** Return to [place] and restore the prior reading metadata. */
    data class RestorePlace(
        val place: LookupPlace?,
        val readingStatus: ReadingStatus? = null,
        val finishedAtMillis: Long? = null,
        val reopenPending: Boolean = false,
    ) : LookupEffect

    /** Commit [place] as the new reading position; [reopen] also clears finished. */
    data class CommitPlace(
        val place: LookupPlace,
        val reopen: Boolean = false,
    ) : LookupEffect

    /** Lookup ended without committing; [recordResumeOffer] asks for the once-only local offer. */
    data class Closed(
        val restore: LookupPlace? = null,
        val recordResumeOffer: Boolean = false,
    ) : LookupEffect
}

class LookupSession {
    var state: LookupState = LookupState()
        private set

    private var savedPlace: LookupPlace? = null

    /** Applies the opening rules for one book or audiobook. */
    fun open(request: LookupOpenRequest): LookupState {
        savedPlace = request.savedPlace
        val finished = request.editionFinished || request.workFinished
        val active =
            when {
                finished -> {
                    ActiveLookup(
                        status = LookupEntryStatus.Finished,
                        media = request.media,
                        savedPlace = request.savedPlace,
                    )
                }

                request.fromReadAlongDetached -> {
                    ActiveLookup(
                        status =
                            if (request.savedPlace != null) {
                                LookupEntryStatus.Started
                            } else {
                                LookupEntryStatus.NotStarted
                            },
                        media = request.media,
                        savedPlace = request.savedPlace,
                        fromReadAlongDetached = true,
                    )
                }

                request.intent == LookupIntent.Lookup || request.fromLookupEdition -> {
                    ActiveLookup(
                        status =
                            if (request.savedPlace != null) {
                                LookupEntryStatus.Started
                            } else {
                                LookupEntryStatus.NotStarted
                            },
                        media = request.media,
                        savedPlace = request.savedPlace,
                    )
                }

                else -> {
                    null
                }
            }
        state = LookupState(active = active)
        return state
    }

    /** True while a lookup is active; all progress saves must be skipped. */
    fun canSaveProgress(): Boolean = state.active == null

    /**
     * An in-reader jump (contents, internal link, page jump, search, note or
     * highlight). On a started EPUB/PDF it enters lookup and keeps the original
     * saved place across repeated jumps. Audiobook scrubbing and chapter jumps
     * never call this; an audio note or citation does.
     */
    fun onJump(
        jump: LookupJump,
        media: LookupMedia,
        savedPlace: LookupPlace? = this.savedPlace,
    ): LookupState {
        if (state.active != null) return state
        if (media == LookupMedia.Audiobook && jump != LookupJump.Note && jump != LookupJump.Highlight) {
            return state
        }
        if (media != LookupMedia.Audiobook && savedPlace == null) {
            // An unstarted book opened directly turns jumps into normal reading.
            return state
        }
        this.savedPlace = savedPlace
        state =
            state.copy(
                active =
                    ActiveLookup(
                        status =
                            if (savedPlace != null) {
                                LookupEntryStatus.Started
                            } else {
                                LookupEntryStatus.NotStarted
                            },
                        media = media,
                        savedPlace = savedPlace,
                    ),
                readAgainConfirmPending = false,
            )
        return state
    }

    /** Called when a jump lands; landing on the saved place never auto-exits. */
    fun onJumpLanded(currentPlace: LookupPlace): LookupState {
        val active = state.active ?: return state
        if (active.status == LookupEntryStatus.Finished) return state
        state =
            state.copy(
                active =
                    active.copy(
                        turnDirection = null,
                        consecutiveTurns = 0,
                    ),
            )
        return state
    }

    /**
     * A normal single page turn in the reader. Landing back on the saved place
     * quietly ends lookup; five turns in one direction emphasize "Read from here".
     */
    fun onPageTurn(
        direction: LookupPageTurn,
        currentPlace: LookupPlace,
    ): LookupState {
        val active = state.active ?: return state
        if (active.status == LookupEntryStatus.Finished) return state
        if (active.status == LookupEntryStatus.Started && active.savedPlace?.matches(currentPlace) == true) {
            state = state.copy(active = null, readAgainConfirmPending = false)
            return state
        }
        val count = if (active.turnDirection == direction) active.consecutiveTurns + 1 else 1
        val emphasized = active.emphasized || count >= SUSTAINED_PAGE_TURNS
        state =
            state.copy(
                active =
                    active.copy(
                        turnDirection = direction,
                        consecutiveTurns = count,
                        emphasized = emphasized,
                    ),
            )
        return state
    }

    /** Active audiobook playback advances the sustained listening timer. */
    fun onPlaybackAdvanced(deltaMillis: Long): LookupState {
        val active = state.active ?: return state
        if (active.media != LookupMedia.Audiobook || deltaMillis <= 0L) return state
        val total = active.activePlaybackMillis + deltaMillis
        state =
            state.copy(
                active =
                    active.copy(
                        activePlaybackMillis = total,
                        emphasized = active.emphasized || total >= SUSTAINED_PLAYBACK_MILLIS,
                    ),
            )
        return state
    }

    /** "Go back" or the reader's back action: restore the place, write nothing. */
    fun goBack(): LookupEffect {
        val active = state.active ?: return LookupEffect.None
        val record = shouldRecordResumeOffer(active)
        state = state.copy(active = null, readAgainConfirmPending = false)
        return LookupEffect.Closed(restore = active.savedPlace, recordResumeOffer = record)
    }

    /** Leaving the reader or app while lookup is active; records an offer when sustained. */
    fun closeWithoutActing(): Boolean {
        val active = state.active ?: return false
        val record = shouldRecordResumeOffer(active)
        state = state.copy(active = null, readAgainConfirmPending = false)
        return record
    }

    /** "Read from here": commit the current place and offer a temporary Undo. */
    fun readFromHere(
        currentPlace: LookupPlace,
        previousReadingStatus: ReadingStatus? = null,
        previousFinishedAtMillis: Long? = null,
        previousReopenPending: Boolean = false,
    ): LookupEffect {
        val active = state.active ?: return LookupEffect.None
        if (active.status == LookupEntryStatus.Finished) return LookupEffect.None
        savedPlace = currentPlace
        state =
            state.copy(
                active = null,
                moveUndo =
                    PlaceMovedUndo(
                        previousPlace = active.savedPlace,
                        readingStatus = previousReadingStatus,
                        finishedAtMillis = previousFinishedAtMillis,
                        reopenPending = previousReopenPending,
                    ),
                readAgainConfirmPending = false,
                resumeOfferVisible = false,
            )
        return LookupEffect.CommitPlace(currentPlace, reopen = false)
    }

    /** "Undo" in the Place moved bar: restore the place and reading status from before the commit. */
    fun undoMove(): LookupEffect {
        val undo = state.moveUndo ?: return LookupEffect.None
        savedPlace = undo.previousPlace
        state = state.copy(moveUndo = null)
        return LookupEffect.RestorePlace(
            place = undo.previousPlace,
            readingStatus = undo.readingStatus,
            finishedAtMillis = undo.finishedAtMillis,
            reopenPending = undo.reopenPending,
        )
    }

    fun dismissMoveUndo(): LookupState {
        state = state.copy(moveUndo = null)
        return state
    }

    /** "Read again" asks for explicit confirmation before clearing finished. */
    fun requestReadAgain(): LookupState {
        if (state.active?.status != LookupEntryStatus.Finished) return state
        state = state.copy(readAgainConfirmPending = true)
        return state
    }

    fun cancelReadAgain(): LookupState {
        state = state.copy(readAgainConfirmPending = false)
        return state
    }

    /** Confirmed "Read again": clear finished and save the place through reopen(). */
    fun confirmReadAgain(currentPlace: LookupPlace): LookupEffect {
        val active = state.active ?: return LookupEffect.None
        if (active.status != LookupEntryStatus.Finished || !state.readAgainConfirmPending) {
            return LookupEffect.None
        }
        savedPlace = currentPlace
        state =
            state.copy(
                active = null,
                moveUndo = null,
                readAgainConfirmPending = false,
                resumeOfferVisible = false,
            )
        return LookupEffect.CommitPlace(currentPlace, reopen = true)
    }

    /** Shows the once-only local resume offer when the book opens at its saved place. */
    fun showResumeOffer(available: Boolean): LookupState {
        val show = available && state.active == null && state.moveUndo == null && savedPlace != null
        state = state.copy(resumeOfferVisible = show)
        return state
    }

    /** Either resume-offer choice clears the once-only offer. */
    fun chooseContinue(): Boolean {
        val shown = state.resumeOfferVisible
        state = state.copy(resumeOfferVisible = false)
        return shown
    }

    fun dismissResumeOffer(): Boolean = chooseContinue()

    /**
     * Read along detached with live text sync: the ebook enters lookup while
     * the audiobook keeps saving on its own normal path.
     */
    fun onReadAlongDetached(place: LookupPlace?): LookupState {
        if (state.active != null) return state
        savedPlace = place
        state =
            state.copy(
                active =
                    ActiveLookup(
                        status =
                            if (place != null) {
                                LookupEntryStatus.Started
                            } else {
                                LookupEntryStatus.NotStarted
                            },
                        media = LookupMedia.Epub,
                        savedPlace = place,
                        fromReadAlongDetached = true,
                    ),
                readAgainConfirmPending = false,
            )
        return state
    }

    /** "Return to audio" ends lookup without committing the browsed place. */
    fun returnToAudio(): LookupState {
        state = state.copy(active = null, readAgainConfirmPending = false)
        return state
    }

    private fun shouldRecordResumeOffer(active: ActiveLookup): Boolean =
        active.emphasized &&
            active.status == LookupEntryStatus.Started &&
            active.savedPlace != null

    companion object {
        const val SUSTAINED_PAGE_TURNS = 5
        const val SUSTAINED_PLAYBACK_MILLIS = 120_000L
    }
}
