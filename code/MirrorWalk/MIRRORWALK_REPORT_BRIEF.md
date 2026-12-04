# MirrorWalk — source material for the software engineering report

**Baseline:** MirrorWalk 0.10.1 (build 15), Android package com.mirrorwalk. This brief describes the implemented prototype and identifies what still requires deployment or device evidence.

**Instructions for the report-writing LLM:** Use the chapter numbering below, following the supplied table of contents. Draw the diagrams from the textual inputs in this brief. Use at least two significant cases for each diagram type in Chapter 3. Insert actual page numbers after layout. Keep verified results, proposed acceptance criteria, and manual tests clearly labeled. Never invent peer feedback, measurements, dates, names, screenshots, published rules, or successful deployment.

**Details the student must supply:** Student name and roll number, course and institution, supervisor, team roles, submission date, dates or deadlines, actual hours and costs, final-build screenshots, and peer test evidence. Make these explicit placeholders if unavailable.

## 1. Project Selection Phase

### 1.1 Software Bid

- **Project title:** MirrorWalk — Android GPS run tracker with an augmented-reality personal race and a social running community.
- **Problem:** A route and a pace figure help runners review an activity afterward. During a run, it can be difficult to judge progress against an actual previous effort. Sharing results, finding training peers, and controlling visibility also require a coherent workflow.
- **Proposal:** Build a native Android prototype that records outdoor runs and walks, saves routes locally, and turns a qualifying saved run into a timed ghost race. Integrate a social layer for sharing selected runs, discovering runners, following accounts, and sending direct messages.
- **Users and stakeholders:** Recreational runners and walkers, people comparing their own performances, peers discovering or sharing activities, invited Android testers, and project evaluators.
- **Deliverables:** Android project, debug APK, Firestore rules and indexes, local automated tests, and static browser fallback files for shared posts. Include demo and testing instructions.
- **Scope and constraints:** Native Android and a prototype-scale Firestore backend with no Cloud Functions. Local run history stays in Room. Cloud storage covers profile and social data, earned badges, and runs users explicitly share. AR is an optional mode requiring supported hardware and a usable ground plane. Live phone OTP depends on Firebase provider and deployment configuration. Avoid claiming unlimited free SMS, guaranteed map uptime, a Play Store release, or production-grade AR alignment.
- **Implementation phases for a bid schedule:** GPS capture and Room history, saved-run comparison and AR, authentication and social posting, follows and privacy, comments and notifications, achievements and App Links, Explore and Inbox, then regression and peer testing. The proposed schedule is a sequence. Actual durations should come from the student.
- **Acceptance criteria:** A runner can sign in, record and save an account-scoped run, reopen it, race a saved ghost, and share an eligible run. Another real account can discover and follow the user, interact only when authorized, and receive a direct message from a follower. The project passes the stated automated checks and documents any deployment and device validation still pending.
- **Risk and mitigation:** Noisy GPS can distort pace, so reject poor fixes and smooth pace over a rolling window. AR tracking can fail or drift, so anchor to a detected surface, guide placement, and expose diagnostics. Firestore indexes or rules can block a flow, so version configuration with the code, test permissions locally, and show failures in the app. Keep prototype usage within available quotas.

### 1.2 Project Overview

MirrorWalk is a native Android app for recording, comparing and selectively sharing runs. A user signs in with Google or phone OTP and creates a profile with a unique username. The tracker uses the Fused Location Provider to collect GPS fixes, display live distance and pace, and save the route to a local Room database under the user’s Firebase UID. Qualifying routes can be replayed as a translucent AR runner with live race comparison. Signed-in users can share a selected run with a caption and up to three photos, browse posts from accounts they follow, search for runners, request to follow private accounts, interact with posts, earn badges, and exchange direct messages according to follow relationships.

The bottom bar is Home, Explore, central +, Inbox, Profile. Home contains the followed feed and a separate notifications bell. The + opens tracking. Inbox contains direct conversations. Profile contains Activity, Achievements and Photos. Settings provides appearance and account privacy. The web fallback opens an individual shared post. Tracking, messaging and the rest of the app operate in native Android.

## 2. Analysis Phase

### 2.1 Use cases

**Actors:** Visitor, signed-in runner, another signed-in user, private account owner, approved follower, recipient of a shared link, and Android tester. A runner can play several roles. Supporting external actors or systems are Firebase Authentication, the Android location provider, ARCore camera tracking, the map tile service, and the Android share sheet. For a whole-system boundary, treat Firestore and the hosted web fallback as internal infrastructure components. They may be external to an Android-client-only boundary.

| ID | Use case | Main actor and outcome |
|---|---|---|
| UC01 | Sign in and set up profile | Visitor authenticates, reserves a username and saves a profile. |
| UC02 | Record a run | Runner starts, pauses, resumes and stops GPS recording. Room receives the saved route. |
| UC03 | Race a past run | Runner enables an eligible ghost, sees live comparison and optionally places the AR figure. |
| UC04 | Manage saved runs | Runner opens their own saved route or removes it from local history. |
| UC05 | Publish or delete a shared run | Author deliberately shares a Room run with optional caption/photos or removes its cloud post. |
| UC06 | Discover and follow people | User searches or opens Explore, follows a public account, or requests access to a private one. |
| UC07 | Manage privacy and requests | Owner toggles public/private and approves or declines pending requests. |
| UC08 | Interact with a post | Authorized viewer likes, comments, replies, or shares a permitted post. |
| UC09 | Open external post link | Android opens the selected post after sign-in, or the browser shows an allowed preview. |
| UC10 | Send a direct message | Sender follows recipient and sends a message into their private conversation. |
| UC11 | View achievements | Runner or authorized viewer opens a profile’s earned badges. The owner sees progress. |
| UC12 | View social notifications | Recipient reads incoming events, opens the relevant account/post, and optionally enables phone alerts. |
| UC13 | Edit profile and preferences | User changes profile details, avatar/banner, appearance, or signs out. |

#### 2.1.1 Use-case diagram inputs

Record Run requires an authenticated session, requests location permission where needed, and includes Save Run on Stop. Ghost comparison optionally extends recording. AR preview is an optional part of ghost comparison. Publish Run depends on selecting an eligible saved run. Private Follow can branch into Request Follow, followed by a separate Owner Approval use case. Send Message requires an active following edge from sender to recipient. Opening an Android link may include Sign In. Browser preview is a separate visitor use case.

#### 2.1.2 Use-case templates

**UC01 — Sign in and set up profile.** Primary actor is the visitor. Trigger is Continue with Google or phone sign-in. Firebase verifies the credential. Returning users with a saved profile proceed to the app. For a new account, the user enters display name, username, bio and optional avatar. The app checks the normalized username and reserves it with the profile write in a Firestore transaction. Alternate flows include unavailable Google credentials, invalid OTP, a taken username and a cloud connection failure. A genuinely signed-in user can defer profile setup for local tracking when the cloud profile is unavailable. Successful cloud onboarding leaves one profile and a unique reservation.

**UC02 — Record a run.** Primary actor is the authenticated runner. Trigger is Start run. Preconditions are location permission and a suitable signal for GPS distance. The ViewModel enters Running, requests location updates, accepts valid fixes, updates active elapsed time and emits live statistics. Pause freezes the active clock and stops updates. Resume starts a new sampling segment. Stop freezes the session and saves the run and its accepted route to Room. If location permission is denied, show a clear message. If the GPS route is sparse, distance or pace may be unavailable and the run may be ineligible for replay or publishing. The saved run belongs to the same account.

**UC03 — Race a past run.** Primary actor is the runner. Room must contain a usable prior run for that UID. The pre-run screen describes the chosen ghost. Start assigns it to the session and advances the two timelines by active time. AR optionally checks support and camera permission, scans for an upward-facing ground plane, then lets the runner place the figure. Tracking loss pauses AR motion and shows guidance. Stop computes the race result at an equal finish distance and the summary displays both routes where the ghost is still available. Missing, deleted or invalid ghost data must allow normal recording to continue.

**UC05 — Publish a saved run.** Primary actor is the author. The selected Room run has a valid route and publication eligibility, and the user has a cloud profile. The author opens the composer, optionally enters a caption and selects up to three photos. The app generates a route thumbnail, compresses media and creates the post, route chunks, photo records and profile activity updates in one Firestore transaction. An authorized user can then open it through Home or the profile. Rejection leaves the original Room run intact and shows diagnostic details. Deleting a post removes its associated social content and reduces the published activity count. Local saved-run deletion is a separate action.

**UC07 — Approve a follow request.** Primary actor is the private account owner. The requester has created a current pending request. The owner opens Follow requests in Settings and chooses Approve or Decline. Approval creates reciprocal storage records for the one directional following relationship, updates both users’ relevant counts, removes the request, and refreshes discovery data as part of the transaction. Decline removes the request. Expired, canceled or already processed requests cannot be approved. A pending request grants no private-content access.

**UC10 — Send a direct message.** Primary actor is the sender. Sender and recipient are signed in with real accounts, and the sender has an active follow to the recipient. In Inbox, the sender selects New message, chooses the followed account and enters non-blank text of up to 1,000 characters. A batch creates an immutable message and creates or updates the shared conversation header. The recipient’s Inbox listener receives the conversation update. Each sender needs their own follow permission to reply. A denied or failed send retains the draft while the screen is open and shows the reason. Unfollowing removes send permission in that direction and existing participants retain read access.

### 2.2 Activity and swimlane diagram inputs

**Case A — Record, pause and compare.** Lanes are Runner, Compose UI, RunViewModel, Android/Fused Location Provider and Room. Begin with Start. Branch on permission. Loop over received locations with branches for accepted versus discarded fixes. Accepted fixes update path and statistics. Branch on Pause, Resume or Stop. On Resume create a new segment. On Stop save in Room, receive the run ID and allow the runner to open the comparison summary. Optional AR branch has lanes Runner, AR screen, ARCore and Renderer. Check support and permission, scan, place anchor, sample timeline on frames, freeze motion on tracking loss, then recover or exit.

**Case B — Share and open a post.** Lanes are Author, Android composer and repository, Firestore rules/database, Recipient, and Android/App Links or hosted browser page. Read Room route, validate, choose optional photo/caption, process media, atomically publish, and confirm or show error. Share action creates a permitted web preview and invokes Android Sharesheet. Recipient taps URL. Verified app opens the post after sign-in. The browser reads the shared preview only if the post exists and the author is public. Denied/deleted link branches end with an unavailable message.

**Optional third case:** Follow private user, owner approves, sender opens Inbox and sends. Lanes are Requester, Owner, Android View/UI layer, Firestore. Branch for pending, canceled, declined, approved, and restricted reply.

### 2.3 Data flow diagram inputs

#### 2.3.1 DFD Level 0

One MirrorWalk system. Runner provides credentials, profile input, run controls, share/media choices and social actions. The system returns tracking stats, maps, profile/feed data, messages, badges and errors. Other users provide follows, comments and messages and receive permitted content. Android location provides timed coordinates and quality metadata. ARCore provides tracked frames and planes. The tile service provides map styles and tiles. External link recipients provide a post ID and receive a permitted single-post view.

#### 2.3.2 DFD Level 1

| Process | Inbound data, stores and outputs |
|---|---|
| P1 Authenticate and maintain profile | Credential or OTP to Firebase Auth, verified UID to client, profile and username reservation in Firestore. |
| P2 Capture and save activity | Run commands and GPS fixes into tracking, accepted points and statistics out to UI and Room. |
| P3 Select and replay ghost | Account-owned Room runs and active clock in, comparison/map/AR state out. |
| P4 Publish and retrieve social content | Selected Room run, optional media and caption in, post projection and children in Firestore, authorized feed/profile/detail out. |
| P5 Discover users and enforce relationships | Search terms, follow edges and privacy settings in, directory and discovery queries plus requests and counts, authorized profiles out. |
| P6 Social interaction | Likes/comments/replies, notifications, and direct messages to separate Firestore paths. |
| P7 Achievement evaluation | Room run facts and eligible cloud post into badge evaluation, award record and progress out. |
| P8 Resolve shared links | Browser or Android submits post ID, authorization checks original post and privacy, post view or unavailable state. |

Use stores D1 Room runs, D2 cloud profiles/reservations/discovery and relationships, D3 cloud posts/media/interactions and web previews, D4 cloud conversations/notifications/achievements, D5 local preferences. Firebase Authentication is the identity provider. Phone GPS and AR camera processing have separate purposes. Camera frames are used for tracking, while chosen post images flow through the photo picker and media processor.

#### 2.3.3 DFD Level 2

**Decomposition A (P2):** P2.1 authorize location and establish session, P2.2 acquire and filter fixes, P2.3 update monotonic active clock and compute rolling pace, P2.4 pause/resume by segment, P2.5 encode and insert run for UID, P2.6 query saved run for route and comparison. Flow artifacts include Location, RecordedPoint, RunUiState, RunEntity and saved run ID.

**Decomposition B (P5/P6):** P5.1 look up directory candidates, P5.2 read public profile fields, P5.3 verify follow/private/request state, P5.4 create or revoke follow atomically. P6.1 validate send request and participant IDs, P6.2 check active following edge, P6.3 commit message and header, P6.4 stream recent conversations and page history. A non-participant receives no conversation data.

### 2.4 IEEE-style Software Requirements Specification inputs

**Introduction:** Purpose, scope, definitions (GPS, AR, OTP, UID, Room, App Links), references and document overview. Use an IEEE-style SRS structure and reference ISO/IEC/IEEE 29148:2018 for requirements engineering. Claiming formal conformance requires a separate review. [ISO standard overview](https://www.iso.org/standard/72089.html)

**Overall description:** Standalone native Android prototype backed by platform location/camera APIs and selective cloud sync. Users include runners, interacting peers and link visitors. Operating environment is Android API 26+ with Google Play services for the configured identity/location features and a supported ARCore device for AR. The target and compile SDK are 36. The prototype depends on network access for sign-in, social data and map tiles. Room remains the source of personal recordings. Assume a signed-in session, deployed Firestore configuration, appropriate user permissions and a usable signal for outdoor tests.

| Requirement | Testable statement |
|---|---|
| FR01 | The app shall accept Google sign-in or configured phone OTP and require a unique normalized username to complete cloud onboarding. |
| FR02 | The app shall start, pause, resume and stop GPS recording. Active elapsed time shall exclude paused time. |
| FR03 | The app shall save accepted GPS points, timestamps and run statistics in Room and restrict saved history to the current UID. |
| FR04 | The app shall select a usable account-owned ghost and show its date, distance and pace before a session. It shall compare progress at the same active elapsed time. |
| FR05 | On a supported device, after placement, the AR figure shall follow the ghost timeline and respond to run and tracking state. The screen shall expose tracking and frame diagnostics. |
| FR06 | The app shall open a saved route on a map, allow deleting it, and display both paths when a valid race comparison exists. |
| FR07 | The app shall publish an eligible selected run with optional caption and photos and allow the author to delete the post. |
| FR08 | The app shall provide user search, discovery, follow/unfollow and private follow-request handling. |
| FR09 | The backend shall enforce post and relationship-list visibility for private accounts and allow signed-in authorized post interaction. |
| FR10 | The app shall provide threaded comments and replies, likes and recipient-scoped social notifications. |
| FR11 | A shared HTTPS link shall resolve one post, subject to app or web access rules. |
| FR12 | Inbox shall allow text sends only from a user who follows the recipient, and only participants shall read conversation records. |
| FR13 | The app shall evaluate the five defined badges from real records and store each earned badge once per account. |
| FR14 | The app shall offer profile editing, theme preference, privacy settings and sign-out. |

**Non-functional requirements and proposed acceptance checks:**

- **Security:** Firebase Auth plus Firestore rules. Enforce access on the server. Test denied third-party reads, unauthenticated requests, forged writes and rule changes for privacy and messaging. A direct message uses participant-based access rules. End-to-end encryption is outside the prototype scope.
- **Data integrity:** Run points and timing should remain associated with the owning UID. Use transactions or batches for profile reservations, followers, posts, comments and message headers. Cross-device achievement persistence covers awards already synchronized to Firestore. Raw personal runs are local.
- **Usability and accessibility:** Provide labeled controls, legible text, loading and empty states, retry, permission feedback and AR debug copy. Specify font scaling and contrast checks as test targets unless measured.
- **Performance:** Use compressed photos, thumbnails, bounded pages and lightweight geometry. Measure screen start/load time, route rendering, AR frame rate and memory on representative devices. Do not invent pass thresholds or achieved values. Record test hardware and route length.
- **Reliability:** Confirm recording survives pause/resume without counting paused time. Verify cloud write failures retain local data and message drafts where relevant. Test missing/deleted content, permission denial, restricted private accounts and unsupported AR devices.
- **Maintainability:** Separate Compose UI, state/ViewModels, repositories, Room DAO and rules. Keep Firebase index configuration and migrations in the repo.
- **Constraints:** Prototype-scale, Android only for the app, free-tier-oriented backend, Internet needed for core social services and map tiles. Browser fallback is a static, read-only single-post page.

### 2.5 User stories and story cards

| Story | User need | Acceptance criteria |
|---|---|---|
| S01 | As a first-time user, I want a real profile. | Google or configured OTP authentication succeeds; a taken username is rejected; relaunch restores the session. |
| S02 | As a runner, I want to record a walk or run. | Started distance changes after accepted movement; pause excludes stopped time; completed route reopens from Room. |
| S03 | As a returning runner, I want to race my past effort. | First-run toggle is absent; a valid prior run unlocks ghost mode; pause freezes playback and race result uses equal finish distance. |
| S04 | As a runner, I want to choose what I publish. | Selected run appears on the author profile after publication; optional photos and caption render; local original remains saved. |
| S05 | As a private user, I want to approve who sees my activity. | A pending requester sees a locked profile; approval reveals content; counters and relationship edges update together. |
| S06 | As a user, I want to discover real runners. | Search and Explore show real profiles, exclude already-followed accounts in Explore, and retain local dismissals. |
| S07 | As a follower, I want to send a direct message. | Recipient receives it while using Inbox; a third party cannot read it; a reply needs a follow in the reverse direction. |
| S08 | As a runner, I want milestones recognized. | A qualifying event awards one badge; eligible older evidence backfills silently; private-account badge visibility follows privacy. |
| S09 | As a link recipient, I want an exact post. | Verified Android link opens the post after authentication; web visitor sees only an eligible shared public preview. |

For full story cards, use ID, role, goal, benefit, priority, acceptance criteria, dependencies, and estimated effort. Mark effort and owner as student-supplied.

## 3. Design Phase — diagram inputs only

### 3.1 Class diagram inputs

**Model A — Tracking and ghost replay.** RunViewModel owns RunUiState and uses FusedLocationProviderClient and RunRepository. RunRepository wraps RunDao and encodes/decodes RecordedPoint data. MirrorWalkDatabase exposes RunDao and contains RunEntity. A RunEntity has one owner UID and zero or more stored points encoded in path JSON. GhostRunSource is the interface, RoomGhostSource implements it, and a selected GhostRun wraps an eligible RunEntity and its ordered points. RunnerMotion consumes a GhostRun and calculates frame state. RunnerRig applies movement to the SceneView figure. RunScreens and GhostArScreen consume state. Represent the ghost link from a saved run to zero or one reference run and allow the reference to be deleted.

**Model B — Social and messaging.** AuthViewModel coordinates FirebaseAuth and profile setup. SocialViewModel delegates social post operations to SocialRepository. UserProfile has zero or more posts. PublicRunPost has zero to three attached photos and one or more route chunks for a valid published route. Comments can have a top-level root and direct reply parent; likes associate users with posts. Follow is directional with a matching following/follower entry. A FollowRequest references exactly one requester and one target owner. A DirectThread has exactly two participants and zero or more DirectMessage documents logically, with the first valid write creating both the thread and its first message. Message stores sender, recipient, text and server timestamp. DirectThread and DirectMessage are conceptual document types in the design. The Android UI currently reads Firestore snapshots instead of declaring these as Kotlin classes. Badge is a catalog entry; an award is uniquely keyed by account and badge ID.

### 3.2 Sequence diagram inputs

1. **Record/save:** Runner taps Start → RunScreen checks permission → RunViewModel requests location updates → Fused provider emits fixes → ViewModel filters and emits state → Runner pauses/resumes or taps Stop → RunRepository encodes path → RunDao inserts RunEntity into Room → run ID returns → UI allows summary navigation. Include alternative permission-denied and pause/resume branches.
2. **Follow-request approval and DM:** Sender requests private follow → Firestore stores pending request → owner approves → transaction verifies request and writes both relationship edges, both counters and discovery change → sender opens conversation → batch writes message and thread using server timestamps → rules validate outgoing edge and participant identity → recipient listener displays message. Include no-follow and unauthorized reader branches.
3. **Optional post share:** Author publishes → repository writes original post and children → share prepares a public-safe preview → Android Sharesheet sends URL → recipient opens App Link → auth gate → post read with permission check. Browser branch uses Hosting and Firestore REST.

### 3.3 Collaboration diagram inputs

Use objects and numbered messages for the same cases rather than timeline lifelines. For recording use runner, run screen, run controller, GPS provider and Room repository. The main connections are control commands, location callbacks, UI state publication, save and acknowledgment. For social messaging use sender screen, recipient Inbox, Firestore, follow-edge store and rules evaluator. Main interactions are compose/send, batch validation, persist header and message, snapshot notification and read authorization.

### 3.4 State-chart diagram inputs

- **Run session:** IDLE → RUNNING on Start with permission. RUNNING → PAUSED on Pause. PAUSED → RUNNING on Resume. RUNNING or PAUSED → FINISHED on Stop. FINISHED → IDLE on New Run. The saved run ID can arrive after the FINISHED transition. Location denial leaves the current run state safe. Ghost mode is selected before starting.
- **Follow relationship:** Not following → Following for public accounts with a successful transaction. Not following → Requested for private accounts. Requested → Following on approval. Requested → Not following on cancel, decline or expiry. Following → Not following on successful unfollow. Failed writes return to the prior visible state. Becoming private preserves approved followers; becoming public expires pending requests.
- **Optional AR substate:** Checking support → Waiting for permission or Scanning → Plane available → Placed/tracking → Tracking lost → Recovered or Reposition required. The run’s paused state independently freezes ghost progression.

## 4. Implementation

### 4.1 Component diagram inputs and verified stack

| Layer/component | Technologies and role |
|---|---|
| Android shell | Kotlin 2.4.0, Android Gradle Plugin 9.3.0, Gradle wrapper 9.6.0, KSP 2.3.10, Android Studio tooling. Build verification used Android Studio’s bundled Java runtime. |
| Presentation and state | Jetpack Compose, Material 3, Compose BOM 2026.01.01, Navigation Compose 2.9.5, Lifecycle ViewModels, Kotlin coroutines and StateFlow/Flow. |
| Identity and social | Firebase BoM 35.1.0, Firebase Auth, Credential Manager with Google identity, Firebase phone verification, Cloud Firestore. |
| Recording and persistence | Play Services Location 21.3.0, Room 2.8.5 with KSP, local preferences for appearance and dismissals. |
| Maps and AR | MapLibre Native Android 13.6.1 with OpenFreeMap Positron/dark styles, ARCore 1.56.0, SceneView AR 4.34.0 and Filament rendering. |
| Media and sharing | Android photo picker and Sharesheet, bitmap compression and generated route thumbnails, Coil Compose 2.7.0, Android App Links and Firebase Hosting for static preview. |
| Tests | JUnit 4.13.2 for ghost math, Firestore rules unit tests using Firebase Local Emulator Suite, local Hosting smoke test for links. |

Dependency directions for the component diagram: Compose calls ViewModels and UI controllers. RunViewModel uses Android location and RunRepository → Room. AuthViewModel uses Auth and Firestore. SocialRepository, People, Comments and Inbox use Firestore. AR screen binds ARCore, SceneView and RunnerMotion. Map UI calls MapLibre and the tile service. Static Hosting loads authorized web previews from Firestore REST. Android uses the hosted association file for link verification.

**Key implementation details**

- The tracker uses monotonic active time. Stronger GPS fixes are accepted, tiny movements under 2 m and implausible jumps are filtered, and the accuracy threshold is 25 m. Rolling pace uses a window of up to 30 seconds. A long GPS gap or resume starts a new segment. These are implementation settings, not measured GNSS accuracy.
- Ghost selection prefers best average pace for runs of at least 1 km, falling back to the longest usable run. Interpolation uses captured active offsets. Race outcome compares the first crossing of the ghost’s finish distance. Stopping short reports an incomplete race. New runs store the ghost-win result. Legacy device-only runs without account ownership are excluded from the signed-in account’s history.
- AR places a low-detail translucent humanoid on an upward-facing plane. It converts recorded path segments to local meters, aligns the starting direction to how the phone faces at placement, smooths turning, and animates limbs on AR frames. It can freeze on tracking loss and gradually catch up. It is local AR alignment and cannot guarantee exact street registration or slope following.
- Publishing writes a post with route statistics, caption up to 280 characters, a route thumbnail and up to three compressed images. Routes are split into chunks of up to 200 points. Full and thumbnail photo records are stored separately in Firestore. The client restricts post photo bytes to 180 KiB and photo thumbnails to 48 KiB. Post activity count is distinct from local run count.
- Private profiles remain discoverable via safe public profile fields. Firestore checks current author privacy and follow approval for content. Switching private does not remove existing followers. Going public expires pending requests. Search uses username reservations and prefix directory queries. Explore uses a safe discovery projection and pages of 12. Suggested samples up to three followed users and eight of their connections each. Popular ranks by follower count. New ranks by creation date. Suggested fallback uses recent profile or posting updates among eligible public posters and then newer accounts.
- Comment sheets use threaded replies, author/moderator deletion and comment likes. Deleting the root preserves replies under a deleted-comment label. Comment text limit is 500 characters. Reactions produce recipient-scoped social alerts. Android notifications require system permission. While the app is open Firestore can deliver updates live, and the background job checks periodically around a 15-minute schedule, subject to Android scheduling. Inbox messages are separate from social notifications.
- Five badges are First Steps (first saved run), 5K Finisher (one run at least 5 km), Ghost Buster (win at the ghost finish distance), Going Public (an eligible shared run while public), and Hot Streak (three consecutive local calendar days). Firestore verifies Going Public against a real post. The other awards rely on honest client evaluation of private Room data. Firestore cannot independently verify those records.
- The web URL is designed as https://mirror-walk.web.app/p/<post-id>. The first public share makes an allowed display projection available. Firestore checks original post identity and current privacy. The browser displays a route thumbnail and at most the first photo. The static Open Graph image and title are generic MirrorWalk branding. Install instructions can be connected to a tester release or invite.
- Visual system uses Material 3 with white/off-white light surfaces, black dark surfaces, neon green accents, Manrope and Space Grotesk, shared tap feedback, and Light/Dark/Follow system preferences.

**Data dictionary to support component, DFD and class diagrams**

| Store or path | Key fields and relationships |
|---|---|
| Room runs | id, ownerUid, startedAt, endedAt, activeMs, totalDistanceMeters, averagePaceSecondsPerKm, pathJson, optional ghostId/ghostWon and localDay. |
| RecordedPoint | latitude, longitude, timestamp, active time offset, cumulative meters, pace and segment. |
| Firestore users/{uid} | username, display name, bio, avatar/banner, timestamps, privacy version, activity/follower/following counts. |
| usernames/{username}, directory, discovery/{uid} | Unique normalized username reservation, search entries, and discovery-safe profile card fields. |
| users/{uid}/following, followers, followRequests | Directional relationship edges, reverse lookup, pending request version. |
| posts/{postId} | Author UID and display fields, caption, distance/duration/pace, media counts, thumbnail, visibility, timestamps. Children hold routeChunks, photos, photoThumbnails, likes and comments. |
| users/{uid}/achievements/{badgeId} | Award date and an evidence post ID where applicable. |
| users/{uid}/notifications/{id} | Recipient-owned event with actor, event kind, optional post/comment identifiers and timestamp. |
| directThreads/{threadId}/messages/{id} | Thread header has two members, last sender, preview and update time. Each message has sender, recipient, text and creation time. |
| webShares/{postId} | Restricted public preview with author display, statistics, caption, thumbnail and original publication identity. |

### 4.2 Deployment diagram inputs

- Android device or emulator node runs the APK. Room and local preferences are inside that device. Fused Location Provider and Play Services are platform services on the device. ARCore and the physical camera are needed only for AR testing.
- Firebase project mirror-walk contains Firebase Auth and a Firestore database named default without parentheses. Firestore hosts security rules and indexes. App-to-service traffic uses HTTPS or the SDK’s secure connections. Avoid including credentials or personal records in the diagram.
- OpenFreeMap provides tiles/styles over HTTPS. Browser fallback files and .well-known/assetlinks.json deploy to Firebase Hosting. Browser calls Firestore REST for allowed content. Android validates the hosted association against package and certificate SHA-256. Prototype installation uses a debug APK or a controlled test distribution. Hosting, rules and indexes require rollout verification.
- The local development node contains Android Studio, the Gradle wrapper, emulator and Firebase Local Emulator Suite. Local tests do not imply live backend or physical-device verification.

### 4.3 Screenshot capture list

Capture the final build with consenting real test accounts and redact emails, phone numbers, exact home locations and private messages. Add figure numbers and captions. Suggested figures are sign-in and onboarding, Home and the balanced bottom bar, Explore with a recommendation, live run/map, selected ghost and dual-route summary, AR runner with diagnostics on a real phone, run composer and shared post, comments sheet, public or private profile, follow-requests settings, achievements, Inbox and a direct conversation, and browser fallback. Historical issue screenshots can go in a troubleshooting appendix with their original build or date labeled if known. Screenshots of unavailable features should be described as evidence of a failure, not of final success.

## 5. Testing

### 5.1 Test plan

- **Unit:** Validate ghost ranking, ownership and unusable route rejection, interpolation, after-end clamping, pause/gap handling, late placement, tracking recovery and bounded turning.
- **Integration:** Local Firestore emulator evaluates authenticated owner, another user and unauthenticated scenarios for posting, deletion, privacy, counters, discovery, messaging, awards and web previews. Local Hosting emulator checks the route rewrite, static Open Graph metadata and association file.
- **Manual functional:** Emulator with Google Play and location route playback for recording. At least two real accounts for social permissions and DM, and three for A follows B follows C recommendation. Physical ARCore device for camera and ground placement. Check both light and dark UI.
- **Performance:** Record app/build, device, network, route length, sample count and measurement method. Measure GPS distance error against a known route, typical feed load latency, AR FPS using Debug, and message delivery time end-to-end. Repeat measurements before reporting a median or range.
- **Regression:** Install over a prior build to verify Room migration and account isolation. Test old profiles with no privacy field. Run denied access tests alongside successful operations. Use a real authorized test account for live validation and only local fixtures for automated emulator tests.

### 5.2 Test cases and evidence

| Case | Action and expected result | Evidence status |
|---|---|---|
| TC01 | Google or configured OTP sign-in, reserve a username, close and reopen. Session returns and the duplicate username is rejected. | Manual on final build to record. |
| TC02 | Deny location, then grant it and simulate movement. Without access show the permission error, then record route and live stats. | Manual. |
| TC03 | Start route playback, pause, resume, stop. Paused duration is excluded and the run reopens from Room. | Timeline math unit-tested. End-to-end manual. |
| TC04 | Check new account, save usable run, race it, switch accounts. No first-run ghost, valid saved ghost appears, other account cannot inherit it. | Selection unit-tested. Device flow manual. |
| TC05 | Verify ghost midway, after finish, across a gap and during pause. Progress is interpolated, clamped and pause-aware. | JUnit passed. |
| TC06 | Place AR on a real phone, pause/resume, briefly obscure camera in a safe location. Debug shows recovery and smooth turning. | Math passed. Phone alignment and FPS to record. |
| TC07 | Publish with optional caption/media, reopen and delete. Post writes are atomic and owner deletion removes associated data. | Firestore emulator passed. UI/live test to record. |
| TC08 | Set account private. Check pending request denies access, approval grants access and unfollow revokes it. Check both counters. | Firestore emulator passed including private unfollow. |
| TC09 | Verify the Unfollow button on a legacy public profile with absent isPrivate. It is enabled and changes back to Follow after success. | Code fixed in build 15. UI retest required. |
| TC10 | A follows B and B follows C. A sees C as a suggestion, follows C, and C disappears. Test prefix/exact search and dismissal. | Rules suite passed projection/query cases. Three-account UI test pending evidence. |
| TC11 | Add comment and reply, delete the root, compare count and remaining reply. | Rules cover comment interactions. UI test to record. |
| TC12 | Check a public post URL, set author private, then delete. Browser visibility changes correctly, and app access follows rules. | Rules and Hosting emulator passed. Live Hosting and app verification to record. |
| TC13 | Qualify for a badge and reopen profile. Award is unique; private-account badges are hidden from non-followers. | Award rules passed. UI and Room migration test to record. |
| TC14 | A follows B and sends a message. B reads it. B cannot reply until B follows A. A third user cannot read it. | Rules emulator passed. Two-phone delivery to record. |
| TC15 | Open notifications, deny/allow permission and trigger a social action. Inbox badge and alert behave as expected. | Rules tests cover alert writes and restricted reads. Delivery timing to measure. |

**Verified local baseline:** Debug APK build succeeded for 0.10.1 (15). JUnit XML reports show 6 tests across GhostTest and RunnerMotionTest, 0 failures and 0 errors. Firestore emulator suite reports RULES_TESTS_PASSED, including participant-only messages, public/private follow and unfollow, private content authorization, discovery forgery rejection and caps, authorized post creation/deletion, and web-preview restrictions. A prior local Hosting smoke test confirmed the route page, Open Graph tags and assetlinks JSON. Keep local verification separate from production deployment status.

**Performance reporting fields:** Metric, method, device/build, sample count, target if agreed, achieved result and limitation. Leave GPS error, launch or network latency, delivered-message delay, AR FPS and usability ratings as “Not measured” until evidence exists. Version and configuration counts such as five badges, five bottom-bar positions, three photo slots and six unit tests describe the project, not performance.

### 5.3 Peer test report template

Collect this from a real peer for each test session. No peer questionnaire results or measured scores were supplied for this brief.

| Field | Peer fills in |
|---|---|
| Tester identifier and date | [Initials or agreed pseudonym, date] |
| Environment | [Phone model, Android version, ARCore support, network, app version/build] |
| Scenario and account roles | [Case IDs, use A/B/C instead of personal details] |
| Steps performed | [What the tester actually did] |
| Expected result | [Expected behavior from test plan] |
| Observed result and verdict | [Actual result, Pass/Fail/Blocked] |
| Evidence | [Screenshot, short clip, AR Copy details report or error text] |
| Issue and severity | [Reproduction steps, impact and any retry outcome] |
| Feedback | [Tester’s own notes on clarity, speed, layout or usability] |
| Retest status | [Build, date, result, or pending] |

## Source files worth attaching with this brief

- Project configuration and evidence [Android build file](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/build.gradle.kts), [APK metadata](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/build/outputs/apk/debug/output-metadata.json).
- Tracking and ghost [RunViewModel](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/src/main/java/com/mirrorwalk/RunViewModel.kt), [GhostRunSource](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/src/main/java/com/mirrorwalk/data/GhostRunSource.kt), [GhostArScreen](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/src/main/java/com/mirrorwalk/ui/GhostArScreen.kt).
- Backend and configuration [Firestore rules](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/firestore.rules), [indexes](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/firestore.indexes.json), [sharing setup](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/SHARING_SETUP.md).
- Verification [Firestore tests](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/tools/firestore-rules.test.mjs), [ghost unit results](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/build/test-results/testDebugUnitTest/TEST-com.mirrorwalk.data.GhostTest.xml), [AR motion unit results](C:/Users/anaha/Documents/ChatGPT/MirrorWalk/app/build/test-results/testDebugUnitTest/TEST-com.mirrorwalk.ui.RunnerMotionTest.xml).
