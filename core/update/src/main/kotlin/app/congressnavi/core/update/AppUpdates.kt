package app.congressnavi.core.update

import android.content.Intent
import kotlinx.coroutines.flow.Flow

/**
 * Finds and installs new versions of this app.
 *
 * All functions are called on the main thread and go on in the background, whatever screen is open. Nothing here
 * touches the map, the position or the settings.
 */
public interface AppUpdates {
    /** Where everyone can download the app. */
    public val downloadPage: String

    /** What to show about updates. */
    public val state: Flow<UpdateState>

    /**
     * Looks for a new version, but only if the visitor wants it and the last search is more than 15 minutes ago.
     * Failures stay silent. Also deletes what an earlier update left behind.
     */
    public fun checkIfDue()

    /** Looks for a new version at once because the visitor asked for it. [UpdateState.search] tells how it went. */
    public fun checkNow()

    /** Turns the search for new versions on or off. Off, the app contacts nobody and offers nothing. */
    public fun setEnabled(enabled: Boolean)

    /** Hides the version on offer, see [Offer.isHidden]. */
    public fun hideOffer()

    /**
     * Downloads and checks the version on offer, or continues where the visitor had to act, up to [UpdateStep.Ready].
     * Over a metered network it asks first, unless [allowMetered] is the answer to that.
     */
    public fun update(allowMetered: Boolean = false)

    /** Installs the version on offer. Android closes the app for that, so only the visitor may start it. */
    public fun install()

    /** Stops the update, deletes what is incomplete and returns to the offer. */
    public fun cancel()

    /** Continues if the visitor has allowed the app to install updates in the meantime. */
    public fun onReturnToApp()

    /**
     * Reports whether the screen of Android was [opened] that [UpdateStep.NeedsPermission] or [UpdateStep.Confirm] asks
     * for. Without it there is no update.
     */
    public fun onSystemScreenOpened(opened: Boolean)
}

/** What there is to say about updates. */
public data class UpdateState(
    /** Whether the app looks for new versions. */
    val enabled: Boolean,
    /** A newer version that runs on this device. */
    val offer: Offer?,
    val step: UpdateStep = UpdateStep.Idle,
    val search: UpdateSearch = UpdateSearch.Idle,
)

/** How a search went that the visitor asked for, see [AppUpdates.checkNow]. */
public enum class UpdateSearch {
    /** Nobody asked, or there is an [UpdateState.offer] now. */
    Idle,
    Running,

    /** There is nothing newer for this device. */
    UpToDate,

    /** GitHub did not answer, or without a version that the app understands. */
    Failed,
}

/** A version that the visitor can install. */
public data class Offer(
    val versionName: String,
    /** The size of the download in bytes. */
    val size: Long,
    /** What is new, as plain English text. Empty if nobody wrote any. */
    val notes: String,
    /** The visitor does not want to be reminded of this version. */
    val isHidden: Boolean,
)

/** How far the installation of an [Offer] is. */
public sealed interface UpdateStep {
    /** Nothing happens until the visitor asks for the update. */
    public data object Idle : UpdateStep

    /** Android does not let this app install anything yet. The visitor changes that in the system settings. */
    public data object NeedsPermission : UpdateStep

    /** The network is metered and the visitor has not agreed to use it. */
    public data object NeedsMeteredConsent : UpdateStep

    /** [received] bytes of the offer are here. */
    public data class Downloading(val received: Long) : UpdateStep

    /** The file is compared with what was announced and with the installed app. */
    public data object Verifying : UpdateStep

    /** The file is here and right. [AppUpdates.install] does the rest. */
    public data object Ready : UpdateStep

    /** Android wants the visitor to agree, which [intent] shows. */
    public data class Confirm(
        val intent: Intent,
        /** Whether the intent was already opened once. */
        val isOpened: Boolean = false,
    ) : UpdateStep

    /** Android is installing. When it is done it ends this process. */
    public data object Installing : UpdateStep

    /** The installed version stays as it was. */
    public data class Failed(val reason: UpdateFailure) : UpdateStep
}

/** Why an update was not installed. */
public enum class UpdateFailure {
    /** There is no connection, or it broke. */
    Offline,

    /** Something in between answered instead of GitHub, such as the login page of a network. */
    Intercepted,

    /** GitHub answered, but not with the file. */
    Server,

    /** The device is full, or cannot write. */
    Storage,

    /** The file is not the one that was announced. */
    Damaged,

    /** The file is no newer version of this app that is signed with the same key, or Android refuses it. */
    Untrusted,

    /** The visitor said no. */
    Declined,

    /** The device does not allow the installation, for example because of a policy. */
    Blocked,

    /** Android could not install it for another reason. */
    Installation,
}
