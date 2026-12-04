# Criteria for Project Selection

We selected **MirrorWalk**, a native Android running application that records GPS routes and lets users race a replay of their own past runs through augmented reality. We evaluated the project on how quickly it could deliver a useful feature, its relevance to users we could reach, the availability of established engineering tools, and whether we could measure its results.

## Time-to-value

The first two-week sprint was scoped around a usable outcome. A runner should be able to **start, pause, and stop a session, save the route locally, and reopen it on a map**. This gave us a feature that peers could test early, even while AR and social features were still in development.

Later increments could each be demonstrated independently:

- Replay a saved run as a ghost and compare live distance and pace.
- Place the ghost in AR on a supported phone.
- Share selected activities and add profiles, follows, privacy controls, and messaging.

This sequencing also made feedback easier to act on. For example, peers could report inaccurate distance or confusing pause controls before those same measurements were used in a ghost race.

### CI/CD

> Each increment should be easy to build, test, and share with peer testers.

MirrorWalk already has a repeatable Gradle build, Kotlin unit tests for ghost movement, and Firestore rules tests that run in the Firebase Local Emulator Suite. A lightweight CI pipeline could run those checks on changes and produce a debug APK for testers. Deployment of Firestore rules and broader APK distribution can remain separate, deliberate steps. This is the proposed automation approach, and the report should distinguish it from the local checks that were actually run.

## Heuristics

### 1. Relevance

MirrorWalk addresses a problem we could observe among student runners and walkers. A recorded distance or average pace describes how a session went, while a replay of a previous effort gives the runner a comparison during the session.

- **Local relevance.** Classmates and recreational runners are accessible stakeholders who can test the app on familiar routes.
- **Immediate applicability.** Recording, route history, and live statistics are useful from the first increment.
- **Near-term impact.** Peers can complete a short run, reopen the saved route, and try to beat it in a later session. Their feedback can guide the next iteration.

### 2. Engine availability

The project relies on established components for its core functions. The **Fused Location Provider** supplies GPS fixes, **Room** stores runs locally, **MapLibre and OpenFreeMap** display routes, and **ARCore with SceneView** handles ground detection and rendering. **Firebase Authentication and Firestore** support identity, shared activities, and access control.

These tools let the team focus on engineering decisions such as filtering GPS noise, keeping the ghost synchronized with active run time, and enforcing privacy. If physical AR testing is delayed, the team can still build and validate recording, saved-route replay, and live comparison.

### 3. Scalability

1. **Scalable by design.** Personal run histories stay on each device. Only activities users choose to share enter the cloud, reducing the data the backend must store and serve.
2. **Operationally deployable.** The Android build can be distributed to peer testers as an APK. Firestore indexes, paginated queries, and compressed images support a larger trial while controlling reads and bandwidth. A wider rollout would require load testing and capacity planning. Prototype tests do not establish large-scale capacity.

### 4. Evaluation Criterion

> MirrorWalk should be selected only if its main features can be checked with repeatable tests and clear outcomes.

| Capability | Proposed evaluation criterion |
|---|---|
| **Run recording** | Record three runs on a measured 500 m route. Aim for an absolute distance error of **5% or less** on each run under comparable outdoor conditions. |
| **Pause and save** | Pause for **30 seconds** during a test run. Confirm that active time excludes the pause and the saved route reopens with the same recorded distance and duration. |
| **Ghost replay** | Compare the ghost's reported distance with the saved timeline at known timestamps. Verify that playback freezes on pause and that the result compares both runners at the same finish distance. |
| **AR placement** | On a supported phone, place the ghost on level ground and confirm it appears while the camera and ground anchor report active tracking. Record the device, conditions, and FPS. Test recovery separately. |
| **Privacy and messaging** | With two real accounts, verify that a private post is inaccessible before follow approval and accessible afterward. Verify that messaging requires the sender to follow the recipient. |

These are **selection and acceptance criteria**. The project report should record measured outcomes separately.

### 5. Higher-order goal

MirrorWalk supports **regular physical activity and personal progress** by giving runners a concrete goal based on their own earlier effort. A practical pilot would ask each peer to record a baseline run, return for a second session, and report whether the ghost comparison helped them judge their pace. This tests the intended experience without assuming a long-term fitness benefit.

## Conclusion

MirrorWalk was selected because its first increment delivers a useful GPS recorder, while ghost racing and social features can be added and evaluated in stages. It addresses a problem relevant to nearby testers, uses established engineering components, and has concrete criteria for recording accuracy, replay, AR placement, and access control. Repeatable builds and tests support frequent delivery and make peer feedback easier to use in the next iteration.
