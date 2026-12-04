import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import firebase from 'firebase/compat/app';
import 'firebase/compat/firestore';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment
} from '@firebase/rules-unit-testing';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const rules = fs.readFileSync(path.join(root, 'firestore.rules'), 'utf8');
const projectId = 'demo-mirrorwalk-rules';
const ownerUid = 'emulator-owner';
const otherUid = 'emulator-other';
const username = 'runner_one';
const localRunId = 987654321;
const postId = `${ownerUid}_${localRunId}`;
const postPath = `posts/${postId}`;
const userPath = `users/${ownerUid}`;
const usernamePath = `usernames/${username}`;

const startedAt = firebase.firestore.Timestamp.fromDate(new Date('2026-11-21T05:34:00.000Z'));
const endedAt = firebase.firestore.Timestamp.fromDate(new Date('2026-11-21T05:35:49.000Z'));
const routePoints = [
  { lat: 12.9716, lng: 77.5946, time: startedAt.toMillis() },
  { lat: 12.9722, lng: 77.5951, time: endedAt.toMillis() }
];
const photo = firebase.firestore.Blob.fromUint8Array(new Uint8Array([255, 216, 255, 217]));

const postData = {
  authorUid: ownerUid,
  authorDisplayName: 'Runner One',
  authorUsername: username,
  authorAvatarUrl: null,
  authorAvatarBase64: null,
  localRunId,
  startedAt,
  endedAt,
  distanceMeters: 120.0,
  durationMillis: 109000,
  averagePaceSecondsPerKm: 941.0,
  routePointCount: routePoints.length,
  routeChunkCount: 1,
  photoCount: 1,
  caption: 'A test-only emulator post.',
  visibility: 'public',
  routeThumbnailBase64: 'A'.repeat(1024),
  createdAt: firebase.firestore.FieldValue.serverTimestamp()
};

let testEnv;

async function seedLegacyProfile() {
  const createdAt = firebase.firestore.Timestamp.fromDate(new Date('2026-11-03T04:28:20.000Z'));
  await testEnv.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    // Mirrors a real pre-counter profile. Counter fields are absent until the atomic
    // publish transaction adds them, as happens for the current MirrorWalk account.
    await db.doc(userPath).set({
      uid: ownerUid,
      displayName: 'Runner One',
      username,
      bio: '',
      avatarUrl: null,
      avatarBase64: null,
      createdAt,
      updatedAt: createdAt
    });
  });
}

async function publishLikeApp(db) {
  const userRef = db.doc(userPath);
  const usernameRef = db.doc(usernamePath);
  const postRef = db.doc(postPath);
  const routeChunkRef = postRef.collection('routeChunks').doc('0000');
  const photoRef = postRef.collection('photos').doc('00');

  return db.runTransaction(async transaction => {
    const userSnapshot = await transaction.get(userRef);
    assert.equal(userSnapshot.exists, true);
    const profile = userSnapshot.data();
    const usernameSnapshot = await transaction.get(usernameRef);
    if (usernameSnapshot.exists) {
      assert.equal(usernameSnapshot.get('uid'), ownerUid);
    } else {
      transaction.set(usernameRef, { uid: ownerUid });
    }

    // No preflight read of postRef: absent posts cannot be read under the public-post rule.
    transaction.set(postRef, postData);
    transaction.set(routeChunkRef, {
      sequence: 0,
      points: routePoints.map(point => ({
        lat: point.lat,
        lng: point.lng,
        time: point.time
      }))
    });
    transaction.set(photoRef, {
      sequence: 0,
      image: photo,
      contentType: 'image/jpeg'
    });
    transaction.update(userRef, {
      activityCount: (profile.activityCount ?? 0) + 1,
      lastActivityPostId: postId,
      followerCount: profile.followerCount ?? 0,
      followingCount: profile.followingCount ?? 0,
      updatedAt: firebase.firestore.FieldValue.serverTimestamp()
    });
    return postId;
  });
}

async function run() {
  testEnv = await initializeTestEnvironment({
    projectId,
    firestore: {
      host: '127.0.0.1',
      port: 8080,
      rules
    }
  });

  try {
    await testEnv.clearFirestore();
    await seedLegacyProfile();

    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    await assertFails(ownerDb.doc(postPath).get());
    console.log('PASS: the old preflight GET on a missing deterministic post is denied (the original failure).');

    const otherDb = testEnv.authenticatedContext(otherUid).firestore();
    await assertFails(otherDb.doc(postPath).set({
      ...postData,
      createdAt: firebase.firestore.FieldValue.serverTimestamp()
    }));
    await assertFails(testEnv.unauthenticatedContext().firestore().doc(postPath).set({
      ...postData,
      createdAt: firebase.firestore.FieldValue.serverTimestamp()
    }));
    console.log('PASS: another authenticated user and an unauthenticated client cannot create the post.');

    await assertSucceeds(publishLikeApp(ownerDb));
    console.log('PASS: authenticated author can atomically create post + route + photo + activity counter.');

    const savedPost = await assertSucceeds(ownerDb.doc(postPath).get());
    const savedChunk = await assertSucceeds(ownerDb.doc(`${postPath}/routeChunks/0000`).get());
    const savedPhoto = await assertSucceeds(ownerDb.doc(`${postPath}/photos/00`).get());
    const savedProfile = await assertSucceeds(ownerDb.doc(userPath).get());
    const savedUsernameReservation = await assertSucceeds(ownerDb.doc(usernamePath).get());
    function discoveryData(profile) {
      return {
        displayName: profile.displayName, username: profile.username, bio: profile.bio,
        avatarUrl: profile.avatarUrl ?? null, avatarBase64: profile.avatarBase64 ?? null,
        activityCount: profile.activityCount ?? 0, followerCount: profile.followerCount ?? 0,
        createdAt: profile.createdAt, isPrivate: profile.isPrivate ?? false,
        activeAt: profile.activityCount > 0 && !profile.isPrivate ? profile.updatedAt : null
      };
    }
    const projected = discoveryData(savedProfile.data());
    const discoverPath = 'discovery/' + ownerUid;
    await assertFails(otherDb.doc(discoverPath).set(projected));
    await assertFails(ownerDb.doc(discoverPath).set({...projected, followerCount:100}));
    await assertSucceeds(ownerDb.doc(discoverPath).set(projected));
    const directory = otherDb.collection('discovery');
    await assertFails(directory.get());
    await assertFails(directory.limit(13).get());
    await assertFails(otherDb.collection('users').limit(12).get());
    await assertFails(testEnv.unauthenticatedContext().firestore().collection('discovery').limit(12).get());
    for (const field of ['followerCount','createdAt','activeAt']) {
      assert.equal((await assertSucceeds(directory.orderBy(field,'desc').limit(12).get())).size,1);
    }
    console.log('PASS: discovery projection, capped reads and forgery denial.');
    const recentActivity = await assertSucceeds(
      ownerDb.collection('posts')
        .where('authorUid', '==', ownerUid)
        .orderBy('createdAt', 'desc')
        .limit(100)
        .get()
    );
    assert.equal(savedPost.get('visibility'), 'public');
    assert.equal(savedChunk.get('sequence'), 0);
    assert.equal(savedPhoto.get('contentType'), 'image/jpeg');
    assert.equal(savedProfile.get('activityCount'), 1);
    assert.equal(savedUsernameReservation.get('uid'), ownerUid);
    assert.equal(recentActivity.size, 1);
    console.log('PASS: author can read the post, route, photo, activity count, and Recent Activity query.');

    const at = firebase.firestore.FieldValue.serverTimestamp();
    const path = 'users/' + ownerUid + '/notifications/like:' + otherUid + ':' + postId + ':';
    const event = { at, actor: otherUid, post: postId, kind: 'like', comment: '' };
    await assertFails(otherDb.doc(path).set(event));
    await assertSucceeds(otherDb.batch()
      .set(otherDb.doc(postPath + '/likes/' + otherUid), { uid: otherUid, createdAt: at })
      .set(otherDb.doc(path), event).commit());
    await assertSucceeds(ownerDb.doc(path).get());
    await assertFails(otherDb.doc(path).get());
    await assertFails(otherDb.doc(path).set(event));
    console.log('PASS: atomic like notification, private inbox, forgery and replay denied.');
    await testEnv.withSecurityRulesDisabled(ctx => ctx.firestore().doc('users/'+otherUid)
      .set({uid:otherUid, username:'runner_two', displayName:'Other Runner', followingCount:0}));
    function notify(db,batch,kind,comment,post=postId) {
      const [actor,to] = db===ownerDb ? [ownerUid,otherUid] : [otherUid,ownerUid];
      return batch.set(db.doc('users/'+to+'/notifications/'+[kind,actor,post,comment].join(':')),
        {actor,kind,post,comment,at}).commit();
    }
    const root = postPath+'/comments/root';
    await assertSucceeds(notify(otherDb,otherDb.batch().update(otherDb.doc(postPath),{discussionAt:at})
      .set(otherDb.doc(root),{authorUid:otherUid,authorUsername:'runner_two',authorDisplayName:'Other Runner',
        text:'Nice',createdAt:at,parentId:null,rootId:null,replyToUsername:null}), 'comment','root'));
    await assertSucceeds(notify(ownerDb,ownerDb.batch().update(ownerDb.doc(root),{likedBy:[ownerUid]}),'heart','root'));
    await assertSucceeds(notify(ownerDb,ownerDb.batch().update(ownerDb.doc(postPath),{discussionAt:at})
      .set(ownerDb.doc(postPath+'/comments/reply'),{authorUid:ownerUid,authorUsername:savedProfile.get('username'),
        authorDisplayName:savedProfile.get('displayName'),text:'Thanks',createdAt:at,parentId:'root',rootId:'root',
        replyToUsername:'runner_two'}),'reply','reply'));
    const src = otherDb.doc('users/'+otherUid), dst = otherDb.doc('users/'+ownerUid);
    await assertSucceeds(notify(otherDb,otherDb.batch().update(src,{followingCount:1,followTarget:ownerUid})
      .update(dst,{followerCount:1}).set(src.collection('following').doc(ownerUid),{})
      .set(dst.collection('followers').doc(otherUid),{})
      .set(otherDb.doc(discoverPath),{...projected,followerCount:1}),'follow','',''));
    await assertSucceeds(otherDb.batch().update(src,{followingCount:0,followTarget:ownerUid})
      .update(dst,{followerCount:0}).delete(src.collection('following').doc(ownerUid))
      .delete(dst.collection('followers').doc(otherUid))
      .set(otherDb.doc(discoverPath),projected).commit());
    console.log('PASS: comment, reply, heart and follow alerts.');
    // Switch with no backfill. A non-follower still sees the profile but no social content.
    const anonymous = testEnv.unauthenticatedContext().firestore();
    const sharePath = 'webShares/' + postId;
    const preview = Object.fromEntries([
      'authorDisplayName', 'authorUsername', 'caption', 'distanceMeters', 'durationMillis',
      'averagePaceSecondsPerKm', 'routeThumbnailBase64', 'photoCount', 'createdAt'
    ].map(field => [field, savedPost.get(field)]));
    await assertFails(anonymous.doc(postPath).get());
    await assertFails(anonymous.doc(sharePath).get());
    await assertFails(anonymous.doc(sharePath).set(preview));
    await assertFails(otherDb.doc(sharePath).set({...preview, caption:'forged'}));
    await assertSucceeds(otherDb.doc(sharePath).set(preview));
    assert.equal((await assertSucceeds(anonymous.doc(sharePath).get())).get('caption'), preview.caption);
    await assertFails(anonymous.collection('webShares').get());
    await assertFails(anonymous.collection(postPath + '/routeChunks').get());
    await assertFails(anonymous.collection(postPath + '/photos').get());
    await assertSucceeds(anonymous.doc(postPath + '/photos/00').get());
    const ownerProfile = ownerDb.doc('users/'+ownerUid);
    const requests = ownerProfile.collection('followRequests');
    const request = otherDb.doc('users/'+ownerUid+'/followRequests/'+otherUid);
    const stranger = testEnv.authenticatedContext('emulator-stranger').firestore();
    const queryFor = db => db.collection('posts').where('authorUid','==',ownerUid)
      .where('visibility','==','public').orderBy('createdAt','desc').limit(50).get();
    await assertSucceeds(queryFor(otherDb));
    await assertSucceeds(ownerDb.batch().update(ownerProfile,{isPrivate:true,privacyVersion:1})
      .set(ownerDb.doc(discoverPath),{...projected,isPrivate:true,activeAt:null}).commit());
    assert.equal((await assertSucceeds(otherDb.doc(discoverPath).get())).get('isPrivate'), true);
    assert.equal((await assertSucceeds(directory.where('activeAt','>',new Date(0)).orderBy('activeAt','desc').limit(12).get())).size,0);
    await assertFails(anonymous.doc(sharePath).get());
    await assertFails(anonymous.doc(postPath + '/photos/00').get());
    await assertFails(otherDb.doc(sharePath).set(preview));
    await assertSucceeds(otherDb.doc(ownerProfile.path).get());
    await assertFails(queryFor(otherDb));
    await assertFails(otherDb.doc(postPath).get());
    for (const child of ['photos','photoThumbnails','comments','likes','routeChunks']) {
      await assertFails(otherDb.doc(postPath).collection(child).get());
    }
    await assertFails(otherDb.collection(ownerProfile.path+'/followers').get());
    await assertSucceeds(ownerDb.doc(postPath).get());
    const earned = ownerProfile.collection('achievements');
    const firstSteps = earned.doc('first_steps');
    const goingPublic = earned.doc('going_public');
    await assertFails(otherDb.doc(firstSteps.path).set({earnedAt:at}));
    await assertFails(earned.doc('unknown_badge').set({earnedAt:at}));
    await assertSucceeds(firstSteps.set({earnedAt:at}));
    await assertFails(firstSteps.set({earnedAt:at}));
    await assertFails(firstSteps.delete());
    await assertFails(otherDb.doc(firstSteps.path).get());
    await assertFails(goingPublic.set({earnedAt:at,postId}));
    const approval = db => {
      const requester = db.doc(src.path), target = db.doc(dst.path);
      return db.batch().update(requester,{followingCount:1,followTarget:ownerUid})
        .update(target,{followerCount:1,approvedSource:otherUid})
        .set(requester.collection('following').doc(ownerUid),{})
        .set(target.collection('followers').doc(otherUid),{})
        .set(db.doc(discoverPath),{...projected,isPrivate:true,activeAt:null,followerCount:1})
        .delete(db.doc(request.path)).commit();
    };
    await assertSucceeds(request.set({version:1}));
    await assertFails(approval(otherDb));
    await assertFails(stranger.doc(request.path).get());
    await assertFails(otherDb.doc(postPath).get());
    await assertSucceeds(ownerProfile.update({isPrivate:false,privacyVersion:2}));
    await assertSucceeds(queryFor(otherDb));
    await assertFails(otherDb.doc('users/'+otherUid+'/achievements/going_public').set({earnedAt:at,postId}));
    await assertFails(goingPublic.set({earnedAt:at,postId:'missing-post'}));
    await assertSucceeds(goingPublic.set({earnedAt:at,postId}));
    await assertSucceeds(otherDb.doc(firstSteps.path).get());
    await assertSucceeds(ownerProfile.update({isPrivate:true,privacyVersion:3}));
    await assertFails(approval(ownerDb));
    const pending = await assertSucceeds(requests.where('version','==',3).get());
    assert.equal(pending.size,0);
    await assertSucceeds(request.set({version:3}));
    const dmPath = 'directThreads/' + [ownerUid,otherUid].sort().join(':');
    const send = (db, from, to, text, messageId) => {
      const thread = db.doc(dmPath);
      const message = thread.collection('messages').doc(messageId);
      return db.batch().set(thread,{
        members:[ownerUid,otherUid].sort(), lastMessageId:messageId, lastSender:from, preview:text, updatedAt:at
      }).set(message,{sender:from,recipient:to,text,createdAt:at}).commit();
    };
    const messageId = 'TestMessage000000001';
    assert.equal((await assertSucceeds(otherDb.doc(dmPath).get())).exists,false);
    await assertFails(send(otherDb,otherUid,ownerUid,'Pending request',messageId));
    await assertSucceeds(approval(ownerDb));
    await assertSucceeds(send(otherDb,otherUid,ownerUid,'Run tomorrow?',messageId));
    await assertFails(send(ownerDb,ownerUid,otherUid,'No follow edge', 'TestMessage000000002'));
    await assertFails(send(stranger,otherUid,ownerUid,'Forged sender','TestMessage000000002'));
    await assertFails(send(otherDb,otherUid,ownerUid,'   ','TestMessage000000002'));
    await assertFails(send(otherDb,otherUid,ownerUid,'x'.repeat(1001),'TestMessage000000002'));
    await assertFails(send(otherDb,otherUid,ownerUid,'Rewrite',messageId));
    await assertFails(stranger.doc(dmPath).get());
    await assertFails(stranger.doc(dmPath+'/messages/'+messageId).get());
    await assertFails(anonymous.doc(dmPath+'/messages/'+messageId).get());
    const inbox = await assertSucceeds(ownerDb.collection('directThreads').where('members','array-contains',ownerUid)
      .orderBy('updatedAt','desc').limit(40).get());
    assert.equal(inbox.size,1);
    assert.equal((await assertSucceeds(ownerDb.doc(dmPath+'/messages/'+messageId).get())).get('text'),'Run tomorrow?');
    assert.equal((await assertSucceeds(ownerDb.doc(dmPath).collection('messages').orderBy('createdAt','desc').limit(40).get())).size,1);
    await assertSucceeds(otherDb.batch()
      .update(src,{followingCount:0,followTarget:ownerUid})
      .update(dst,{followerCount:0})
      .delete(src.collection('following').doc(ownerUid))
      .delete(dst.collection('followers').doc(otherUid))
      .set(otherDb.doc(discoverPath),{...projected,followerCount:0,isPrivate:true,activeAt:null})
      .commit());
    await assertFails(otherDb.doc(postPath).get());
    assert.equal((await assertSucceeds(ownerProfile.get())).get('followerCount'),0);
    assert.equal((await assertSucceeds(src.get())).get('followingCount'),0);
    await assertFails(send(otherDb,otherUid,ownerUid,'After unfollow','TestMessage000000002'));
    await assertSucceeds(otherDb.doc(dmPath+'/messages/'+messageId).get());
    await assertSucceeds(request.set({version:3}));
    await assertSucceeds(approval(ownerDb));
    console.log('PASS: private-account unfollow removes both edges, updates both counters and revokes access.');
    console.log('PASS: direct messages require the sender to follow the recipient, and only participants can read.');
    await assertFails(otherDb.doc(sharePath).get());
    await assertSucceeds(otherDb.doc(postPath).get());
    await assertSucceeds(otherDb.doc(goingPublic.path).get());
    await assertFails(stranger.collection(earned.path).get());
    console.log('PASS: badge IDs, ownership, immutable dates, real public-post evidence and privacy.');

    await assertSucceeds(queryFor(otherDb));
    await assertSucceeds(otherDb.doc(postPath).get());
    await assertSucceeds(otherDb.doc(postPath).collection('comments').get());
    await assertSucceeds(otherDb.doc(postPath).collection('routeChunks').get());
    await assertSucceeds(otherDb.collection(ownerProfile.path+'/following').get());
    await assertFails(queryFor(stranger));
    await assertSucceeds(ownerProfile.update({isPrivate:false,privacyVersion:4}));
    await assertSucceeds(ownerProfile.update({isPrivate:true,privacyVersion:5}));
    await assertSucceeds(queryFor(otherDb));
    const counts = await assertSucceeds(ownerProfile.get());
    assert.equal(counts.get('followerCount'),1);
    assert.equal((await assertSucceeds(src.get())).get('followingCount'),1);
    console.log('PASS: private post IDs, queries, media, comments, likes and connections blocked until approval. Existing followers retained and stale requests expired.');


    // Seed child interactions as emulator-only fixtures so owner cascade deletion is
    // verified against real document shapes without adding test data to Firebase.
    await testEnv.withSecurityRulesDisabled(async context => {
      const db = context.firestore();
      await db.doc(`${postPath}/likes/${otherUid}`).set({
        uid: otherUid,
        createdAt: firebase.firestore.Timestamp.fromDate(new Date('2026-11-21T05:36:00.000Z'))
      });
      await db.doc(`${postPath}/comments/other-comment`).set({
        authorUid: otherUid,
        authorDisplayName: 'Other Runner',
        authorUsername: 'runner_two',
        text: 'Nice route!',
        createdAt: firebase.firestore.Timestamp.fromDate(new Date('2026-11-21T05:36:10.000Z'))
      });
    });

    await assertFails(otherDb.doc(postPath).delete());
    await assertFails(testEnv.unauthenticatedContext().firestore().doc(postPath).delete());
    console.log('PASS: another authenticated user and an unauthenticated client cannot delete the post.');

    const deleteBatch = ownerDb.batch();
    const childDocuments = (await Promise.all(
      ['routeChunks', 'photos', 'likes', 'comments'].map(collectionName =>
        ownerDb.collection(`${postPath}/${collectionName}`).get()
      )
    )).flatMap(snapshot => snapshot.docs);
    assert.equal(childDocuments.length, 6);
    childDocuments.forEach(document => deleteBatch.delete(document.ref));
    deleteBatch.delete(ownerDb.doc(postPath));
    deleteBatch.update(ownerDb.doc(userPath), {
      activityCount: 0,
      lastActivityPostId: postId,
      followerCount: 1,
      followingCount: 0,
      updatedAt: firebase.firestore.FieldValue.serverTimestamp()
    });
    await assertSucceeds(deleteBatch.commit());
    await assertFails(anonymous.doc(sharePath).get());
    console.log('PASS: web preview is exact, read-only to visitors and unavailable for private or deleted posts.');
    const afterDeleteProfile = await assertSucceeds(ownerDb.doc(userPath).get());
    const afterDeleteActivity = await assertSucceeds(
      ownerDb.collection('posts').where('authorUid', '==', ownerUid).get()
    );
    assert.equal(afterDeleteProfile.get('activityCount'), 0);
    assert.equal(afterDeleteActivity.size, 0);
    console.log('PASS: author can delete the post, route, photos, other users’ likes/comments, and decrement activity count.');
  } finally {
    await testEnv.cleanup();
  }
  console.log('RULES_TESTS_PASSED');
}

run().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
