package com.mirrorwalk.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore

internal fun discovery(uid: String) = FirebaseFirestore.getInstance("default").collection("discovery").document(uid)

internal fun discoveryFields(profile: DocumentSnapshot, updates: Map<String, Any?> = emptyMap()): Map<String, Any?> =
    discoveryFields(profile.data.orEmpty() + updates)

internal fun discoveryFields(profile: Map<String, Any?>): Map<String, Any?> {
    val count = (profile["activityCount"] as? Number)?.toLong() ?: 0L
    val privateAccount = profile["isPrivate"] == true
    return mapOf(
        "displayName" to profile["displayName"],
        "username" to profile["username"],
        "bio" to profile["bio"],
        "avatarUrl" to profile["avatarUrl"],
        "avatarBase64" to profile["avatarBase64"],
        "activityCount" to count,
        "followerCount" to (profile["followerCount"] ?: 0L),
        "createdAt" to profile["createdAt"],
        "isPrivate" to privateAccount,
        "activeAt" to if (!privateAccount && count > 0) profile["updatedAt"] else null
    )
}
