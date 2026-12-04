package com.mirrorwalk.data

import com.google.firebase.firestore.*

internal fun inbox(uid: String) = FirebaseFirestore.getInstance("default")
    .collection("users").document(uid).collection("notifications")

internal fun alert(owner: String, actor: String, kind: String, post: String = "", comment: String = "") =
    if (owner == actor) null else inbox(owner).document("$kind:$actor:$post:$comment") to
        mapOf("actor" to actor, "kind" to kind, "post" to post, "comment" to comment,
            "at" to FieldValue.serverTimestamp())
