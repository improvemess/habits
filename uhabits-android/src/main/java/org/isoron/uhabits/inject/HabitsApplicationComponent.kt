/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.inject

import android.content.Context
import kotlinx.coroutines.Dispatchers
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides
import org.isoron.platform.io.AndroidFileOpener
import org.isoron.platform.io.DatabaseOpener
import org.isoron.platform.io.FileOpener
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.ExternalEntryWriter
import org.isoron.uhabits.core.io.GenericImporter
import org.isoron.uhabits.core.io.Logging
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.core.reminders.ReminderScheduler
import org.isoron.uhabits.core.sharing.DeviceIdentity
import org.isoron.uhabits.core.sharing.DeviceTokenStore
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendPinStore
import org.isoron.uhabits.core.sharing.FriendStore
import org.isoron.uhabits.core.sharing.FriendsApi
import org.isoron.uhabits.core.sharing.FriendsService
import org.isoron.uhabits.core.sharing.FriendsTransport
import org.isoron.uhabits.core.sharing.FriendshipsApi
import org.isoron.uhabits.core.sharing.GrantInbox
import org.isoron.uhabits.core.sharing.GrantService
import org.isoron.uhabits.core.sharing.GrantsApi
import org.isoron.uhabits.core.sharing.HttpFriendsApi
import org.isoron.uhabits.core.sharing.HttpSharingApi
import org.isoron.uhabits.core.sharing.IdentityKeyStorage
import org.isoron.uhabits.core.sharing.IdentityRegistrations
import org.isoron.uhabits.core.sharing.IdentityService
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.InboxApi
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.JointHabitExit
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.JointProgressService
import org.isoron.uhabits.core.sharing.JointPublisher
import org.isoron.uhabits.core.sharing.JointSync
import org.isoron.uhabits.core.sharing.OutboundWriteStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.SasStore
import org.isoron.uhabits.core.sharing.ServerSessions
import org.isoron.uhabits.core.sharing.ShareAccess
import org.isoron.uhabits.core.sharing.ShareStore
import org.isoron.uhabits.core.sharing.ShareSyncer
import org.isoron.uhabits.core.sharing.ShareWriterStore
import org.isoron.uhabits.core.sharing.SharedByMe
import org.isoron.uhabits.core.sharing.SharingApi
import org.isoron.uhabits.core.sharing.SharingService
import org.isoron.uhabits.core.sharing.WriteAccess
import org.isoron.uhabits.core.sharing.WriteInbox
import org.isoron.uhabits.core.sharing.WriteSender
import org.isoron.uhabits.core.sharing.WritesApi
import org.isoron.uhabits.core.tasks.CoroutineTaskRunner
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.database.AndroidDatabase
import org.isoron.uhabits.database.AndroidDatabaseOpener
import org.isoron.uhabits.homeassistant.CompanionAppTransport
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.intents.IntentParser
import org.isoron.uhabits.intents.IntentScheduler
import org.isoron.uhabits.intents.PendingIntentFactory
import org.isoron.uhabits.io.AndroidLogging
import org.isoron.uhabits.notifications.AndroidNotificationTray
import org.isoron.uhabits.preferences.SharedPreferencesStorage
import org.isoron.uhabits.receivers.ReminderController
import org.isoron.uhabits.sharing.JointNotifications
import org.isoron.uhabits.sharing.JointUpdates
import org.isoron.uhabits.sharing.KeystoreIdentityKeyStorage
import org.isoron.uhabits.sharing.ShareSyncWork
import org.isoron.uhabits.sharing.SharedPreferencesDeviceIdStorage
import org.isoron.uhabits.sharing.SharedPreferencesDeviceTokenStore
import org.isoron.uhabits.sharing.SharedPreferencesFriendPins
import org.isoron.uhabits.sharing.SharedPreferencesIdentityRegistrations
import org.isoron.uhabits.sharing.SharedPreferencesSasStore
import org.isoron.uhabits.sharing.WriteNotifications
import org.isoron.uhabits.sharing.memberName
import org.isoron.uhabits.sharing.scheduleFriendsSync
import org.isoron.uhabits.sharing.scheduleFriendsWaiting
import org.isoron.uhabits.sharing.schedulePeriodicWriteInbox
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.widgets.WidgetUpdater
import java.io.File
import java.util.TimeZone

private const val MILLIS_PER_HOUR = 3_600_000L

@AppScope
@Component
abstract class HabitsApplicationComponent(
    @get:Provides @get:AppContext
    val appContext: Context,
    @get:Provides val dbFile: File
) {
    abstract val commandRunner: CommandRunner
    abstract val companionAppTransport: CompanionAppTransport

    @get:AppContext
    abstract val context: Context
    abstract val deviceIdentity: DeviceIdentity
    abstract val friendsService: FriendsService
    abstract val friendsTransport: FriendsTransport
    abstract val genericImporter: GenericImporter
    abstract val habitList: HabitList
    abstract val friendConnections: FriendConnections
    abstract val sharedByMe: SharedByMe
    abstract val friendStore: FriendStore
    abstract val grantService: GrantService
    abstract val grantInbox: GrantInbox
    abstract val identityService: IdentityService
    abstract val intentFactory: IntentFactory
    abstract val intentParser: IntentParser
    abstract val logging: Logging
    abstract val midnightTimer: MidnightTimer
    abstract val modelFactory: ModelFactory
    abstract val notificationTray: NotificationTray
    abstract val ownerIdentityStore: OwnerIdentityStore
    abstract val pendingIntentFactory: PendingIntentFactory
    abstract val preferences: Preferences
    abstract val reminderScheduler: ReminderScheduler
    abstract val reminderController: ReminderController
    abstract val shareAccess: ShareAccess
    abstract val shareStore: ShareStore
    abstract val shareWriterStore: ShareWriterStore
    abstract val friendPinStore: FriendPinStore
    abstract val inboundWriteStore: InboundWriteStore
    abstract val jointHabitStore: JointHabitStore
    abstract val jointSync: JointSync
    abstract val jointGroups: JointGroups
    abstract val jointProgress: JointProgressService
    abstract val jointPublisher: JointPublisher
    abstract val jointUpdates: JointUpdates
    abstract val outboundWriteStore: OutboundWriteStore
    abstract val writeSender: WriteSender
    abstract val writeInbox: WriteInbox
    abstract val shareSyncer: ShareSyncer
    abstract val sharingService: SharingService
    abstract val taskRunner: TaskRunner
    abstract val widgetPreferences: WidgetPreferences
    abstract val widgetUpdater: WidgetUpdater
    abstract val writeAccess: WriteAccess

    val db: AndroidDatabase
        get() = providedDb

    private val providedDb: AndroidDatabase by lazy {
        AndroidDatabase(DatabaseUtils.openDatabase())
    }

    @AppScope
    @Provides
    open fun preferences(storage: SharedPreferencesStorage): Preferences =
        Preferences(storage)

    @AppScope
    @Provides
    open fun reminderScheduler(
        sys: IntentScheduler,
        commandRunner: CommandRunner,
        habitList: HabitList,
        widgetPreferences: WidgetPreferences
    ): ReminderScheduler =
        ReminderScheduler(commandRunner, habitList, sys, widgetPreferences)

    @AppScope
    @Provides
    open fun notificationTray(
        taskRunner: TaskRunner,
        commandRunner: CommandRunner,
        preferences: Preferences,
        screen: AndroidNotificationTray
    ): NotificationTray =
        NotificationTray(taskRunner, commandRunner, preferences, screen)

    @AppScope
    @Provides
    open fun widgetPreferences(storage: SharedPreferencesStorage): WidgetPreferences =
        WidgetPreferences(storage)

    @AppScope
    @Provides
    open fun modelFactory(): ModelFactory = SQLModelFactory(providedDb)

    @AppScope
    @Provides
    open fun ownerIdentityStore(): OwnerIdentityStore = OwnerIdentityStore(providedDb)

    @AppScope
    @Provides
    open fun shareStore(): ShareStore = ShareStore(providedDb)

    @AppScope
    @Provides
    open fun shareWriterStore(): ShareWriterStore = ShareWriterStore(providedDb)

    @AppScope
    @Provides
    open fun inboundWriteStore(): InboundWriteStore = InboundWriteStore(providedDb)

    @AppScope
    @Provides
    open fun jointHabitStore(): JointHabitStore = JointHabitStore(providedDb)

    @AppScope
    @Provides
    open fun jointSync(
        store: JointHabitStore,
        shares: ShareStore,
        friendStore: FriendStore,
        pins: FriendPinStore,
        habitList: HabitList,
        commandRunner: CommandRunner,
        modelFactory: ModelFactory,
        preferences: Preferences,
        identity: IdentityService
    ): JointSync = JointSync(
        store,
        shares,
        friendStore,
        pins,
        habitList,
        commandRunner,
        modelFactory,
        preferences,
        identity::fingerprint,
        { System.currentTimeMillis() },
        onOutboxChanged = { ShareSyncWork.scheduleSync(appContext) },
        onSettingsChanged = { JointNotifications.settingsChanged(appContext, pins, habitList, it) }
    )

    @AppScope
    @Provides
    open fun jointGroups(
        jointSync: JointSync,
        store: JointHabitStore,
        friends: FriendsService,
        pins: FriendPinStore,
        habitList: HabitList,
        commandRunner: CommandRunner,
        modelFactory: ModelFactory,
        preferences: Preferences,
        sharing: SharingService,
        grants: GrantService,
        access: ShareAccess,
        inbox: GrantInbox,
        identity: IdentityService,
        logging: Logging,
        shareSyncer: ShareSyncer
    ): JointGroups = JointGroups(
        jointSync,
        store,
        friends,
        pins,
        habitList,
        commandRunner,
        modelFactory,
        preferences,
        sharing,
        grants,
        access,
        inbox,
        identity::fingerprint,
        logging
    ) { shareSyncer.sync() }

    @AppScope
    @Provides
    open fun jointHabitExit(updates: JointUpdates): JointHabitExit = updates

    @AppScope
    @Provides
    open fun jointProgress(
        store: JointHabitStore,
        jointSync: JointSync,
        groups: JointGroups,
        friendStore: FriendStore,
        habitList: HabitList,
        preferences: Preferences
    ): JointProgressService = JointProgressService(
        store,
        jointSync,
        groups,
        friendStore,
        habitList,
        dayOf = { millis ->
            val local = millis + TimeZone.getDefault().getOffset(millis)
            LocalDate.fromUnixTime(local - preferences.midnightDelayHours * MILLIS_PER_HOUR)
        },
        nameOf = { appContext.memberName(it) }
    )

    @AppScope
    @Provides
    open fun jointPublisher(
        store: JointHabitStore,
        shareStore: ShareStore,
        progress: JointProgressService,
        habitList: HabitList,
        jointSync: JointSync
    ): JointPublisher = JointPublisher(
        store,
        shareStore,
        progress,
        habitList,
        jointSync,
        { System.currentTimeMillis() }
    ) { ShareSyncWork.scheduleSync(appContext) }

    @AppScope
    @Provides
    open fun outboundWriteStore(): OutboundWriteStore = OutboundWriteStore(providedDb)

    @AppScope
    @Provides
    open fun sharingApi(): SharingApi = HttpSharingApi()

    @AppScope
    @Provides
    open fun httpFriendsApi(): HttpFriendsApi = HttpFriendsApi()

    @AppScope
    @Provides
    open fun friendsApi(api: HttpFriendsApi): FriendsApi = api

    @AppScope
    @Provides
    open fun friendshipsApi(api: HttpFriendsApi): FriendshipsApi = api

    @AppScope
    @Provides
    open fun grantsApi(api: HttpFriendsApi): GrantsApi = api

    @AppScope
    @Provides
    open fun inboxApi(api: HttpFriendsApi): InboxApi = api

    @AppScope
    @Provides
    open fun writesApi(api: HttpFriendsApi): WritesApi = api

    @AppScope
    @Provides
    open fun friendPinStore(store: SharedPreferencesFriendPins): FriendPinStore = store

    @AppScope
    @Provides
    open fun sasStore(store: SharedPreferencesSasStore): SasStore = store

    @AppScope
    @Provides
    open fun identityKeyStorage(storage: KeystoreIdentityKeyStorage): IdentityKeyStorage = storage

    @AppScope
    @Provides
    open fun identityRegistrations(storage: SharedPreferencesIdentityRegistrations): IdentityRegistrations = storage

    @AppScope
    @Provides
    open fun identityService(
        keys: IdentityKeyStorage,
        registrations: IdentityRegistrations,
        api: FriendsApi
    ): IdentityService = IdentityService(keys, registrations, api) { System.currentTimeMillis() }

    @AppScope
    @Provides
    open fun friendConnections(
        identity: IdentityService,
        api: FriendshipsApi,
        pins: FriendPinStore,
        sas: SasStore,
        writers: ShareWriterStore,
        friendStore: FriendStore
    ): FriendConnections = FriendConnections(
        identity,
        api,
        pins,
        sas,
        { serverUrl, friendshipId ->
            writers.removeFriendship(serverUrl, friendshipId)
            // The friend's habits must not stay visible after the removal.
            friendStore.deleteFriendship(serverUrl, friendshipId)
        }
    ) {
        System.currentTimeMillis()
    }

    @AppScope
    @Provides
    open fun grantService(
        identity: IdentityService,
        friendships: FriendshipsApi,
        grants: GrantsApi,
        sharingApi: SharingApi,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity
    ): GrantService = GrantService(
        identity,
        friendships,
        grants,
        ServerSessions(sharingApi, deviceTokenStore, ownerIdentityStore, deviceIdentity)
    )

    @AppScope
    @Provides
    open fun grantInbox(
        identity: IdentityService,
        friendships: FriendshipsApi,
        inbox: InboxApi,
        pins: FriendPinStore,
        store: FriendStore,
        friends: FriendsService,
        jointSync: JointSync
    ): GrantInbox = GrantInbox(
        identity,
        friendships,
        inbox,
        pins,
        store,
        friends,
        jointSync::jointIdsAwaiting
    ) { System.currentTimeMillis() }

    @AppScope
    @Provides
    open fun writeInbox(
        identity: IdentityService,
        friendships: FriendshipsApi,
        writes: WritesApi,
        pins: FriendPinStore,
        shareStore: ShareStore,
        shareWriterStore: ShareWriterStore,
        inboundWriteStore: InboundWriteStore,
        sharingApi: SharingApi,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity,
        habitList: HabitList,
        commandRunner: CommandRunner,
        notificationTray: NotificationTray,
        shareSyncer: ShareSyncer,
        pendingIntentFactory: PendingIntentFactory
    ): WriteInbox = WriteInbox(
        identity,
        friendships,
        writes,
        pins,
        shareStore,
        shareWriterStore,
        inboundWriteStore,
        ServerSessions(sharingApi, deviceTokenStore, ownerIdentityStore, deviceIdentity),
        habitList,
        commandRunner,
        ExternalEntryWriter(habitList, commandRunner, notificationTray),
        publish = { shareSyncer.sync() },
        onApplied = { WriteNotifications.applied(appContext, pins, habitList, pendingIntentFactory, it) }
    ) { System.currentTimeMillis() }

    @AppScope
    @Provides
    open fun shareAccess(
        shareStore: ShareStore,
        sharingApi: SharingApi,
        grantService: GrantService,
        pins: FriendPinStore,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity,
        writers: ShareWriterStore,
        jointSync: JointSync
    ): ShareAccess = ShareAccess(
        shareStore,
        sharingApi,
        grantService,
        pins,
        ServerSessions(sharingApi, deviceTokenStore, ownerIdentityStore, deviceIdentity),
        writers,
        { System.currentTimeMillis() },
        jointSync
    ) { ShareSyncWork.scheduleSync(appContext) }

    @AppScope
    @Provides
    open fun writeAccess(
        writers: ShareWriterStore,
        sharingApi: SharingApi,
        writesApi: WritesApi,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity
    ): WriteAccess = WriteAccess(
        writers,
        sharingApi,
        writesApi,
        ServerSessions(sharingApi, deviceTokenStore, ownerIdentityStore, deviceIdentity),
        onAllowed = { ShareSyncWork.schedulePeriodicWriteInbox(appContext) }
    ) { System.currentTimeMillis() }

    @AppScope
    @Provides
    open fun deviceTokenStore(store: SharedPreferencesDeviceTokenStore): DeviceTokenStore = store

    @AppScope
    @Provides
    open fun shareSyncer(
        shareStore: ShareStore,
        habitList: HabitList,
        sharingApi: SharingApi,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity,
        logging: Logging,
        jointSync: JointSync
    ): ShareSyncer = ShareSyncer(
        shareStore,
        habitList,
        sharingApi,
        deviceTokenStore,
        ownerIdentityStore,
        deviceIdentity,
        logging,
        jointSync
    )

    @AppScope
    @Provides
    open fun sharingService(
        shareStore: ShareStore,
        sharingApi: SharingApi,
        deviceTokenStore: DeviceTokenStore,
        ownerIdentityStore: OwnerIdentityStore,
        deviceIdentity: DeviceIdentity,
        jointSync: JointSync
    ): SharingService = SharingService(
        shareStore,
        sharingApi,
        ServerSessions(sharingApi, deviceTokenStore, ownerIdentityStore, deviceIdentity),
        { System.currentTimeMillis() },
        { ShareSyncWork.scheduleSync(appContext) },
        jointSync
    )

    @AppScope
    @Provides
    open fun sharedByMe(shareStore: ShareStore, sharing: SharingService, grants: GrantService): SharedByMe =
        SharedByMe(shareStore, sharing, grants)

    @Provides
    @AppScope
    open fun friendStore(): FriendStore = FriendStore(providedDb)

    @AppScope
    @Provides
    open fun friendsService(
        friendStore: FriendStore,
        sharingApi: SharingApi,
        logging: Logging,
        jointSync: JointSync
    ): FriendsService =
        FriendsService(friendStore, sharingApi, logging, jointSync::sync) { System.currentTimeMillis() }

    @AppScope
    @Provides
    open fun writeSender(
        store: OutboundWriteStore,
        friendStore: FriendStore,
        identity: IdentityService,
        friendships: FriendshipsApi,
        writes: WritesApi,
        sharingApi: SharingApi,
        pins: FriendPinStore,
        logging: Logging
    ): WriteSender = WriteSender(
        store,
        friendStore,
        identity,
        friendships,
        writes,
        sharingApi,
        pins,
        logging,
        { System.currentTimeMillis() }
    ) {
        // Sends right away if there is a connection, then looks for the answer every 15 minutes.
        ShareSyncWork.scheduleFriendsSync(appContext)
        ShareSyncWork.scheduleFriendsWaiting(appContext)
    }

    @AppScope
    @Provides
    open fun friendsTransport(shareStore: ShareStore): FriendsTransport =
        FriendsTransport(shareStore, { System.currentTimeMillis() }) { ShareSyncWork.scheduleSync(appContext) }

    @AppScope
    @Provides
    open fun deviceIdentity(storage: SharedPreferencesDeviceIdStorage): DeviceIdentity =
        DeviceIdentity(storage)

    @AppScope
    @Provides
    open fun habitList(list: SQLiteHabitList): HabitList = list

    @AppScope
    @Provides
    open fun databaseOpener(opener: AndroidDatabaseOpener): DatabaseOpener = opener

    @AppScope
    @Provides
    open fun logging(): Logging = AndroidLogging()

    @AppScope
    @Provides
    open fun taskRunner(): TaskRunner = CoroutineTaskRunner(
        mainDispatcher = Dispatchers.Main,
        ioDispatcher = Dispatchers.IO
    )

    @AppScope
    @Provides
    open fun fileOpener(): FileOpener =
        AndroidFileOpener(appContext.assets, appContext.filesDir)
}
