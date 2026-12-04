# MirrorWalk shared run links

The canonical link is `https://mirror-walk.web.app/p/<post-id>`. MirrorWalk uses Firebase Hosting on Spark and the existing Firestore database named `default` without parentheses. The Android package is `com.mirrorwalk`.

## Set up Hosting and publish securely

1. Open [Firebase Hosting for mirror-walk](https://console.firebase.google.com/project/mirror-walk/hosting). If this is the first setup, click **Get started** and follow the start wizard to create the default site. Confirm the site ID is **mirror-walk**. If the console gives the site another ID, update the domain in **ShareRun.kt**, **AndroidManifest.xml**, and **hosting/post.html**, and the site ID in **firebase.json**, before building and deploying.
2. In Android Studio, open **View → Tool Windows → Terminal** in the MirrorWalk project. Run `npx firebase login` and use the Google account that manages the project. If the default site has not been created and the console asks you to initialize it, run `npx firebase init hosting --project mirror-walk` from a temporary empty directory to avoid overwriting MirrorWalk’s checked-in Hosting configuration. Choose **Use an existing project → mirror-walk** and the default Hosting site.
3. In Firebase Console, select **Firestore Database → default → Security → Rules**. Compare the deployed rules with the project’s `firestore.rules`, preserve any unrelated console-only changes, then publish the updated rules. The feature adds no indexes.
4. From the MirrorWalk project terminal, run `npx firebase deploy --only hosting --project mirror-walk`. The project already has the Hosting configuration, including the `/p/**` rewrite and `/.well-known/assetlinks.json`. The rules can also be deployed through the CLI with `npx firebase deploy --only firestore:rules --project mirror-walk` if you have compared the live rules.
5. Open [the hosted association file](https://mirror-walk.web.app/.well-known/assetlinks.json). It must return HTTP 200 with JSON over HTTPS and no redirect. Check the package and certificate list. Check [Hosting usage](https://console.firebase.google.com/project/mirror-walk/hosting/usage) and Firestore usage after sharing.

If App Check enforcement is enabled on Firestore, signed-out REST visitors will need a compatible web App Check integration. Keep the existing enforcement in place and verify this with a signed-out browser before distributing links.

### Optional custom domain

In **Hosting → View site → Add custom domain**, enter a domain you already own, leave redirect disabled, then click **Continue**. Use your registrar’s **DNS management** page to add exactly the TXT and routing records shown in the Firebase wizard. Return to Firebase, click **Verify**, and wait for **Connected** and HTTPS. Update the domain in the three files named above, redeploy, and rebuild. Serve the same association file directly over HTTPS on every host included in an Android App Links manifest. Domain registration is separate from Firebase’s included HTTPS and custom-domain connection. [Firebase custom domain steps](https://firebase.google.com/docs/hosting/custom-domain)

## Certificate fingerprints

**Debug APK.** The checked-in association file contains the fingerprint for the APK signed by this workspace’s debug certificate. To obtain the fingerprint again in Android Studio, choose **View → Tool Windows → Gradle**, expand **MirrorWalk → Tasks → android**, and double-click **signingReport**. In the output find **Variant: debug → SHA-256**. If the task list is hidden, run `./gradlew signingReport` in the Terminal. Use the fingerprint from the machine that built the exact APK being tested.

**Release APK.** In Android Studio use **Build → Generate Signed App Bundle or APK → APK**, select the signing keystore and alias, choose **release**, and finish the wizard. In **Terminal**, use the installed Android SDK build-tools command `apksigner verify --print-certs PATH_TO_RELEASE_APK`. Read the **Signer certificate SHA-256 digest**. Group the hex digits into pairs separated by colons and uppercase them. If you use Play App Signing in the future, in Play Console open **Setup → App integrity → App signing** and copy SHA-256 under **App signing key certificate**, since that is what signs installed Play builds. [Android certificate and verification guide](https://developer.android.com/training/app-links/troubleshoot)

Open **hosting/.well-known/assetlinks.json**, add the release fingerprint to `sha256_cert_fingerprints` alongside debug, and deploy Hosting again. Only the certificate fingerprint is public. Keep signing keystores and passwords private. Add fingerprints under **Firebase Console → Project settings → General → Your apps → com.mirrorwalk → Add fingerprint** if you also need Firebase sign-in to recognize the new signing certificate. Google sign-in may also need the new certificate’s SHA-1. That Firebase registration is separate from Android’s website verification.

## Wire the Get the app button to an installer

Spark Hosting blocks APK uploads. The fallback button currently opens an installation information page because no distribution URL has been supplied. For free tester distribution, use **Firebase Console → App Distribution → Releases → com.mirrorwalk**. Drop in the signed build 12 APK, select testers, and click **Distribute**. If you want a reusable opt-in URL, open **Invite links → New invite link**, select the Android app and a test group, then create and copy the invite URL. Add an HTTPS button pointing to that URL in **hosting/get-app.html** and deploy Hosting again. Testers still accept the invitation and return to the original post link after installation. App Distribution supports 500 testers per project and 200 per group by default. Releases expire after 150 days and individual invitations after 30 days. [Distribution steps](https://firebase.google.com/docs/app-distribution/android/distribute-console) · [Invite links](https://firebase.google.com/docs/app-distribution/create-invite-links) · [Limits](https://firebase.google.com/docs/app-distribution/troubleshooting)

## Test without Logcat

1. Install the build 12 APK. An older APK will open the browser. On Android, open **Settings → Apps → MirrorWalk → Open by default**. Ensure **Open supported links** is enabled and look for **mirror-walk.web.app** under supported web addresses. Tap the actual link in a message or email to confirm Android opens the app directly. Typing it into a browser address bar is a browser test.
2. In MirrorWalk, share a real public run with a photo. The Android share sheet should include a short message and a clean HTTPS URL. In an incognito browser on a laptop, open that link. Check that it shows the matching caption, route image, stats, and first photo. The static social card uses MirrorWalk branding. WhatsApp, Instagram, and other targets decide whether to show a preview or preserve the share text.
3. Tap the public link on the phone with MirrorWalk closed, then again while it’s already open. Each tap should open that exact post. Sign out, tap again, sign in, and check that the original post opens after sign-in or onboarding.
4. Set the author private and refresh the same link in an incognito browser. The web response should be unavailable. In the app, a non-follower should see the access message and an approved follower should still see the post. Delete a test post, reload its link, and confirm both surfaces show it as unavailable.
5. For definitive on-device verification without Logcat, use the Android Studio Terminal with the phone connected, or an emulator, and run the commands below. Allow Android time to fetch the association, then look for `mirror-walk.web.app: verified`.

```powershell
adb shell pm verify-app-links --re-verify com.mirrorwalk
adb shell pm get-app-links com.mirrorwalk
```

A browser preview loads only the selected shared snapshot and first photo document. Firestore rules check current privacy and the existing parent post on every read. The public feed, full coordinate chunks, reactions, profile documents, and photo listings remain protected. Social crawlers get one static branded Open Graph card. Per-post social titles, stats and artwork would need bespoke HTML generation or static publishing for each post. Already viewed media and cached chat previews cannot be recalled from recipients’ devices.
