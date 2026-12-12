@file:Suppress("ktlint")

package org.isoron.uhabits.shots

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.sharing.*
import org.isoron.uhabits.inject.AppContext
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.sharing.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

class World {
    var me: String = ""
    var friendsEmpty = false
    var down = false
    val alice = IdentityKeys.generate()
    val bob = IdentityKeys.generate()
    val carol = IdentityKeys.generate()
    val dave = IdentityKeys.generate()
    var grant: InboxItem? = null

    fun peer(name: String, k: IdentityKeys) =
        FriendPeer("$name-id", k.x25519PublicKeyEncoded, k.ed25519PublicKeyEncoded, k.fingerprint, name)

    fun check() {
        if (down) throw SharingApiException(null, "down")
    }
}

class FakeIdentity(private val world: World) : FriendsApi {
    override suspend fun discover(serverUrl: String) = ServerInfo(listOf("v1"), "2.3.0", listOf("friends-v1"))
    override suspend fun registerIdentity(serverUrl: String, x25519PublicKey: String, ed25519PublicKey: String, signature: String, name: String?, deviceToken: String?) =
        RegisteredIdentity("me-id", "me", world.me, null)
    override suspend fun createChallenge(serverUrl: String, identityId: String) = IdentityChallenge("c", "bm9uY2U", "2099")
    override suspend fun createSession(serverUrl: String, identityId: String, challengeId: String, signature: String) =
        IdentitySession("it_x", "2099")
    override suspend fun bindOwner(serverUrl: String, sessionToken: String, deviceToken: String) = "o"
}

class FakeFriendships(private val world: World) : FriendshipsApi {
    private fun friendship(name: String, k: IdentityKeys) = FriendshipSummary(
        "friendship-$name", true, null, FriendshipPeer(name, name, k.fingerprint), "2026", null
    )

    override suspend fun createFriendCode(serverUrl: String, sessionToken: String, displayName: String?, ttlHours: Int?) =
        FriendCode("id", "Zq3v1mT0cX8yWb2nA5rK4g", "$serverUrl/friend/Zq3v1mT0cX8yWb2nA5rK4g", world.me, "2099-01-01T12:00:00Z")
    override suspend fun resolveFriendCode(serverUrl: String, code: String) =
        ResolvedFriendCode(world.peer("Carol", world.carol), "2099-01-01T12:00:00Z")
    override suspend fun sendFriendRequest(serverUrl: String, sessionToken: String, code: String, displayName: String?) =
        SentFriendRequest("r", "pending", world.peer("Carol", world.carol), "2099")
    override suspend fun listFriendRequests(serverUrl: String, sessionToken: String): List<FriendRequest> {
        world.check()
        if (world.friendsEmpty) return emptyList()
        return listOf(
            FriendRequest("req-carol", FriendRequest.Direction.INCOMING, FriendRequest.State.PENDING, world.peer("Carol", world.carol), "2026", "2099"),
            FriendRequest("req-dave", FriendRequest.Direction.OUTGOING, FriendRequest.State.PENDING, world.peer("Dave", world.dave), "2026", "2099")
        )
    }
    override suspend fun acceptFriendRequest(serverUrl: String, sessionToken: String, requestId: String) =
        AcceptedFriendship("f", world.peer("Carol", world.carol))
    override suspend fun declineFriendRequest(serverUrl: String, sessionToken: String, requestId: String) = Unit
    override suspend fun cancelFriendRequest(serverUrl: String, sessionToken: String, requestId: String) = Unit
    override suspend fun listFriendships(serverUrl: String, sessionToken: String): List<FriendshipSummary> {
        world.check()
        if (world.friendsEmpty) return emptyList()
        return listOf(friendship("Alice", world.alice), friendship("Bob", world.bob))
    }
    override suspend fun getFriendship(serverUrl: String, sessionToken: String, friendshipId: String): FriendshipDetail {
        val k = world.alice
        return FriendshipDetail(
            friendshipId, true, "Alice", "Alice",
            listOf(FriendDevice("Alice-id", k.x25519PublicKeyEncoded, k.ed25519PublicKeyEncoded, k.fingerprint, null, true))
        )
    }
    override suspend fun deleteFriendship(serverUrl: String, sessionToken: String, friendshipId: String) = Unit
}

class FakeInbox(private val world: World) : InboxApi {
    override suspend fun listInbox(serverUrl: String, sessionToken: String): List<InboxItem> {
        world.check()
        return listOfNotNull(world.grant)
    }
    override suspend fun redeemGrant(serverUrl: String, sessionToken: String, grantId: String, displayName: String?) =
        GrantRedemption("s", "r", "rt_x", 1, "active")
    override suspend fun discardGrant(serverUrl: String, sessionToken: String, grantId: String) = Unit
}

class FakeGrants : GrantsApi {
    override suspend fun uploadGrants(serverUrl: String, deviceToken: String, friendshipId: String, shareId: String, keyRevision: Int, senderIdentityId: String, grants: List<GrantUpload>) =
        emptyList<UploadedGrant>()
    override suspend fun listShareGrants(serverUrl: String, deviceToken: String, shareId: String) = emptyList<PendingGrant>()
}

class FakeSharing : SharingApi {
    private fun offline(): Nothing = throw SharingApiException(null, "offline")
    override suspend fun discover(serverUrl: String) = ServerInfo(listOf("v1"), "2.3.0", listOf("friends-v1"))
    override suspend fun createOwner(serverUrl: String, identity: OwnerIdentity) = Unit
    override suspend fun registerDevice(serverUrl: String, identity: OwnerIdentity, deviceId: String) = "dt_x"
    override suspend fun createShare(serverUrl: String, deviceToken: String, meta: String) = "s"
    override suspend fun putMeta(serverUrl: String, deviceToken: String, shareId: String, meta: String) = Unit
    override suspend fun putEntries(serverUrl: String, deviceToken: String, shareId: String, entries: List<EntryUpload>) = Unit
    override suspend fun endShare(serverUrl: String, deviceToken: String, shareId: String) = Unit
    override suspend fun heartbeat(serverUrl: String, deviceToken: String) = Unit
    override suspend fun listReaders(serverUrl: String, deviceToken: String, shareId: String) =
        listOf(Reader("r", "Alice", "2026", "friendship-Alice"))
    override suspend fun removeReader(serverUrl: String, deviceToken: String, shareId: String, readerId: String) = Unit
    override suspend fun removeFriendAccess(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) = Unit
    override suspend fun rotateKey(serverUrl: String, deviceToken: String, shareId: String, keyRevision: Int, meta: String): KeyRotated = offline()
    override suspend fun readShare(serverUrl: String, readerToken: String, shareId: String, since: Long): ShareContent = offline()
    override suspend fun leaveShare(serverUrl: String, readerToken: String) = Unit
}

@AppScope
@Component
abstract class ShotsComponent(
    @get:Provides @get:AppContext appContext: Context,
    @get:Provides dbFile: File,
    @get:Provides val world: World
) : HabitsApplicationComponent(appContext, dbFile) {
    @AppScope
    @Provides
    override fun sharingApi(): SharingApi = FakeSharing()

    @AppScope
    @Provides
    override fun friendsApi(api: HttpFriendsApi): FriendsApi = FakeIdentity(world)

    @AppScope
    @Provides
    override fun friendshipsApi(api: HttpFriendsApi): FriendshipsApi = FakeFriendships(world)

    @AppScope
    @Provides
    override fun inboxApi(api: HttpFriendsApi): InboxApi = FakeInbox(world)

    @AppScope
    @Provides
    override fun grantsApi(api: HttpFriendsApi): GrantsApi = FakeGrants()
}

@RunWith(AndroidJUnit4::class)
@LargeTest
class ScreenshotsTest : BaseUserInterfaceTest() {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ui = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val world = World()
    private var theme = "light"
    private lateinit var shots: ShotsComponent
    private val out by lazy { File(context.getExternalFilesDir(null), "friends-shots").apply { mkdirs() } }

    @Test
    fun light() = run("light", 2)

    @Test
    fun dark() = run("dark", 1)

    private fun run(name: String, mode: Int) {
        theme = name
        val app = context.applicationContext as HabitsApplication
        val original = app.component
        shots = ShotsComponent::class.create(context, org.isoron.uhabits.utils.DatabaseUtils.getDatabaseFile(context), world)
        HabitsApplication.component = shots
        val pins = SharedPreferencesFriendPins(context)
        try {
            shots.preferences.theme = mode
            world.me = shots.identityService.fingerprint()
            seed(pins)
            screens()
        } finally {
            shots.friendStore.findAll().forEach { shots.friendStore.delete(it.id) }
            pins.clear()
            pins.ownDisplayName = null
            FriendsStatus(context).clear()
            shots.identityService.deleteIdentity()
            HabitsApplication.component = original
        }
    }

    private fun seed(pins: SharedPreferencesFriendPins) {
        fun pin(name: String, k: IdentityKeys, verified: Boolean, state: FriendPin.State = FriendPin.State.PINNED) = pins.put(
            FriendPin(
                SERVER, if (state == FriendPin.State.PINNED) name else "$name-id", k.x25519PublicKeyEncoded, k.ed25519PublicKeyEncoded,
                k.fingerprint, name, 0, state, if (state == FriendPin.State.PINNED) "friendship-$name" else null, verified
            )
        )
        pins.ownDisplayName = "Oliver"
        pin("Alice", world.alice, true)
        pin("Bob", world.bob, false)
        pin("Dave", world.dave, false, FriendPin.State.PROVISIONAL)
        follow("run", "friendship-Alice", "Running", 3)
        follow("read", "friendship-Alice", "Read a book before going to sleep", 8)
        follow("water", "friendship-Bob", "Drink water", 11)
        follow("old", null, "Meditate", 5)
        val habit = shots.habitList.getByPosition(0)
        shots.shareStore.insert("mine", habit.uuid!!, SERVER, ShareKey.generate(), LocalDate(2015, 1, 1), 0)
        val me = shots.identityService.identityKeys()
        val sealed = kotlinx.coroutines.runBlocking { FriendCrypto.sealGrant(ShareKey.generate(), "offer", 1, me.x25519PublicKey, me.fingerprint) }
        val message = FriendCrypto.grantSignatureMessage(SERVER, "offer", 1, world.alice.fingerprint, me.fingerprint, sealed)
        world.grant = InboxItem("g-1", "friendship-Alice", "offer", 1, sealed, "Alice-id", world.alice.sign(message), "a", "b")
    }

    private fun follow(shareId: String, friendshipId: String?, name: String, color: Int) {
        val store = shots.friendStore
        val share = store.insert(SERVER, Redemption(shareId, "reader", "token", "active"), ShareKey.generate(), 0, friendshipId = friendshipId)
        store.update(
            share.id, share.status, 1,
            SharedHabitMetadata(name, "", "", color, 1, 1, HabitEvent.Type.YES_NO, "", null, null, historyStart = LocalDate(2015, 1, 1))
        )
        for (i in listOf(0, 1, 2, 4, 5)) store.setEntry(share.id, getToday().minus(i), Entry.YES_MANUAL)
    }

    private fun shot(name: String) {
        ui.waitForIdle()
        Thread.sleep(1200)
        ui.takeScreenshot(File(out, "$theme-$name.png"))
    }

    private fun open(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        ui.waitForIdle()
    }

    private fun open(cls: Class<*>) = open(Intent(context, cls))

    private fun tap(text: String) {
        ui.wait(Until.hasObject(By.text(text)), 3000)
        ui.findObject(By.text(text))?.click()
        ui.waitForIdle()
    }

    private fun screens() {
        FriendsStatus(context).waiting = 2
        open(ListHabitsActivity::class.java)
        shot("01-list")
        open(FriendsActivity::class.java)
        shot("02-friends")
        ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 5, 20)
        shot("03-friends-bottom")
        open(FriendActivity.intent(context, SERVER, "Alice"))
        shot("04-friend")
        ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 5, 20)
        tap("Details")
        ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 5, 20)
        shot("05-friend-details")
        tap("Remove friend")
        shot("06-remove")
        open(FriendHabitActivity.intent(context, shots.friendStore.findAll().first().id))
        shot("07-habit")
        open(RequestActivity.incoming(context, SERVER, "req-carol"))
        shot("08-request")
        open(OfferActivity.intent(context, SERVER, "g-1"))
        shot("09-offer")
        open(CompareActivity.intent(context, SERVER, "Alice"))
        shot("10-compare")
        open(FriendConnectionsActivity::class.java)
        shot("11-add")
        tap("Show my code")
        shot("12-code")
        world.down = true
        open(FriendsActivity::class.java)
        shot("13-offline")
        world.down = false
        world.friendsEmpty = true
        world.grant = null
        SharedPreferencesFriendPins(context).clear()
        shots.friendStore.findAll().forEach { shots.friendStore.delete(it.id) }
        FriendsStatus(context).clear()
        open(FriendsActivity::class.java)
        shot("14-empty")
        tap("Your name")
        ui.findObject(By.desc("Your name"))?.click()
        shot("15-name")
    }

    private companion object {
        const val SERVER = "https://habits.invalid"
    }
}
