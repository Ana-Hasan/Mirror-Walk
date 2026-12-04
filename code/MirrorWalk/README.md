# MirrorWalk

MirrorWalk is a native Android run tracker with local Room storage and a Firebase social account layer.

## Maps

Maps use MapLibre with OpenFreeMap's public OpenStreetMap style. No API key or billing account is required; the device needs an internet connection to load map tiles.

## Run

Open this folder in Android Studio, let Gradle sync, choose an emulator image that includes Google Play, and run the `app` configuration.

## Firebase account setup

The app uses Firebase Authentication for Google and phone sign-in and Cloud Firestore for user profiles. Keep the project on the no-cost Spark plan. Real SMS verification is only available on Firebase's Blaze plan; on Spark, phone sign-in is for console-configured test numbers and fixed codes. Do not enable billing if the project must remain free.

1. Create a Firebase project and register the Android application ID `com.mirrorwalk`.
2. Run the Gradle `signingReport` task and add the debug SHA-1 and SHA-256 fingerprints to the Android app in Firebase Project settings. Add release fingerprints only if you later distribute a release-signed app.
3. Enable Google and Phone under Authentication > Sign-in method. Set a support email for Google sign-in and configure a test phone number with a fixed verification code for development.
4. Create the default Cloud Firestore database and publish `firestore.rules` from this project.
5. Download the refreshed `google-services.json` and place it at `app/google-services.json`.
6. Do not enable Firebase Cloud Storage. User-selected avatars are JPEG-compressed to at most 64 KiB and stored in the profile document; Firestore has a 1 MiB per-document limit and free daily read/write quotas.

The Firebase Spark plan has a Firestore free quota of 1 GiB stored data, 50,000 document reads/day, 20,000 writes/day, 20,000 deletes/day, and 10 GiB/month outbound transfer. Exceeding quotas requires an upgrade; Spark does not automatically charge a card.

For emulator testing, use a Google Play system image with a signed-in Google account. For phone OTP, use only the fixed test number and code configured in Firebase; this sends no SMS and needs no SIM. Real phone numbers cannot receive OTP while staying on Spark.
