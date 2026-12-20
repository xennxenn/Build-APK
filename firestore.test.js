const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');
const firestore = require('/usr/local/lib/node_modules/@firebase/rules-unit-testing/node_modules/@firebase/firestore');

const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  serverTimestamp,
  Timestamp,
} = firestore;

const PROJECT_ID = 'demo-dootv-rules-test';
const DATABASE_ID = 'ai-studio-android-cinebeam-8d0e109a-30a2-4e16-a1a7-6eda674ab7d8';

let testEnv;

function validUserPayload(uid, email, overrides = {}) {
  return {
    userId: uid,
    email,
    displayName: 'Test Viewer',
    photoUrl: 'https://lh3.googleusercontent.com/a/example',
    activeProfileId: 'profile_037hdd',
    activeBaseUrl: 'https://www.037-hddmovies.com/',
    preferredAudioTrack: 'THAI_DUB',
    adBlockEnabled: true,
    lastDeviceName: 'Pixel 9 Pro',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    lastLoginAt: serverTimestamp(),
    ...overrides,
  };
}

function validHistoryPayload(uid, overrides = {}) {
  return {
    userId: uid,
    movieUrl: 'https://www.037-hddmovies.com/movie/sample-1',
    title: 'Sample Action Movie',
    thumbnailUrl: 'https://www.037-hddmovies.com/img/poster.jpg',
    backdropUrl: '',
    categoryName: 'แอคชั่น',
    quality: 'HD',
    audioTrack: 'THAI_DUB',
    episodeLabel: 'ตอนที่ 1',
    sourceUrl: 'https://stream.example.com/playlist.m3u8',
    positionMs: 120000,
    durationMs: 7200000,
    favorite: true,
    liveTv: false,
    siteName: '037-HDDMovies',
    watchedAt: serverTimestamp(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

function validCustomProfilePayload(uid, overrides = {}) {
  return {
    userId: uid,
    name: 'My Movie Site',
    baseUrl: 'https://example-movies.com/',
    badgeLabel: 'เว็บส่วนตัว',
    sortOrder: 100,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: '127.0.0.1',
      port: 8085,
      rules: fs.readFileSync('firestore.rules', 'utf8'),
    },
  });
});

test.after(async () => {
  await testEnv.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

test('1. Unauthenticated users cannot read or write any collection', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(getDoc(doc(unauthDb, 'users', 'alice')));
  await assertFails(getDocs(collection(unauthDb, 'users')));
  await assertFails(setDoc(doc(unauthDb, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com')));
  await assertFails(getDocs(collection(unauthDb, 'users/alice/watchHistory')));
  await assertFails(getDoc(doc(unauthDb, 'unknown', 'doc1')));
});

test('2. Owner can create, read, update own profile, watchHistory, and customProfiles', async () => {
  const aliceDb = testEnv.authenticatedContext('alice', {
    email: 'alice@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertSucceeds(
    setDoc(doc(aliceDb, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com'))
  );
  const snap = await assertSucceeds(getDoc(doc(aliceDb, 'users', 'alice')));
  assert.strictEqual(snap.data().activeProfileId, 'profile_037hdd');

  await assertSucceeds(
    updateDoc(doc(aliceDb, 'users', 'alice'), {
      activeProfileId: 'profile_nunghd4k',
      activeBaseUrl: 'https://www.nunghd4k.com/',
      updatedAt: serverTimestamp(),
      lastLoginAt: serverTimestamp(),
    })
  );

  await assertSucceeds(
    setDoc(doc(aliceDb, 'users/alice/watchHistory', 'item_1'), validHistoryPayload('alice'))
  );
  await assertSucceeds(
    updateDoc(doc(aliceDb, 'users/alice/watchHistory', 'item_1'), {
      positionMs: 450000,
      watchedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(getDocs(collection(aliceDb, 'users/alice/watchHistory')));

  await assertSucceeds(
    setDoc(doc(aliceDb, 'users/alice/customProfiles', 'custom_1'), validCustomProfilePayload('alice'))
  );
  await assertSucceeds(deleteDoc(doc(aliceDb, 'users/alice/customProfiles', 'custom_1')));
});

test('3. Non-admin users cannot list /users or access another user data (cross-user isolation)', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com'));
    await setDoc(doc(db, 'users/alice/watchHistory', 'h1'), validHistoryPayload('alice'));
  });

  const bobDb = testEnv.authenticatedContext('bob', {
    email: 'bob@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertFails(getDocs(collection(bobDb, 'users')));
  await assertFails(getDoc(doc(bobDb, 'users', 'alice')));
  await assertFails(getDocs(collection(bobDb, 'users/alice/watchHistory')));
  await assertFails(setDoc(doc(bobDb, 'users/alice/watchHistory', 'h2'), validHistoryPayload('bob')));
  await assertFails(deleteDoc(doc(bobDb, 'users', 'alice')));
});

test('4. Verified admin kuaityo.pro@gmail.com can list all users and read any watchHistory, but cannot mutate other users', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com'));
    await setDoc(doc(db, 'users/alice/watchHistory', 'h1'), validHistoryPayload('alice'));
  });

  const adminDb = testEnv.authenticatedContext('admin_uid', {
    email: 'kuaityo.pro@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);

  const usersSnap = await assertSucceeds(getDocs(collection(adminDb, 'users')));
  assert.strictEqual(usersSnap.size, 1);

  const histSnap = await assertSucceeds(getDocs(collection(adminDb, 'users/alice/watchHistory')));
  assert.strictEqual(histSnap.size, 1);

  // Admin is read-only for other users' documents
  await assertFails(deleteDoc(doc(adminDb, 'users', 'alice')));
  await assertFails(deleteDoc(doc(adminDb, 'users/alice/watchHistory', 'h1')));
});

test('5. Email Spoofing Red Team: unverified kuaityo.pro@gmail.com is DENIED admin access', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com'));
    await setDoc(doc(db, 'users/alice/watchHistory', 'h1'), validHistoryPayload('alice'));
  });

  const spoofAdminDb = testEnv.authenticatedContext('attacker', {
    email: 'kuaityo.pro@gmail.com',
    email_verified: false,
  }).firestore(DATABASE_ID);

  await assertFails(getDocs(collection(spoofAdminDb, 'users')));
  await assertFails(getDoc(doc(spoofAdminDb, 'users', 'alice')));
  await assertFails(getDocs(collection(spoofAdminDb, 'users/alice/watchHistory')));
});

test('6. Validation red team: unexpected fields, future timestamps, negative positionMs, immutable createdAt/userId', async () => {
  const aliceDb = testEnv.authenticatedContext('alice', {
    email: 'alice@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);

  // Extra rogue field rejected
  await assertFails(
    setDoc(doc(aliceDb, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com', { role: 'admin' }))
  );

  // Spoofed email different from auth token rejected
  await assertFails(
    setDoc(doc(aliceDb, 'users', 'alice'), validUserPayload('alice', 'kuaityo.pro@gmail.com'))
  );

  // Future timestamp rejected
  const futureTs = Timestamp.fromMillis(Date.now() + 3600_000);
  await assertFails(
    setDoc(doc(aliceDb, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com', { createdAt: futureTs }))
  );

  // Valid create then try mutating immutable createdAt
  await assertSucceeds(
    setDoc(doc(aliceDb, 'users', 'alice'), validUserPayload('alice', 'alice@gmail.com'))
  );
  await assertFails(
    updateDoc(doc(aliceDb, 'users', 'alice'), {
      createdAt: Timestamp.fromMillis(1700000000000),
      updatedAt: serverTimestamp(),
      lastLoginAt: serverTimestamp(),
    })
  );

  // Negative positionMs rejected
  await assertFails(
    setDoc(doc(aliceDb, 'users/alice/watchHistory', 'h_bad'), validHistoryPayload('alice', { positionMs: -10 }))
  );

  // Invalid doc ID rejected
  await assertFails(
    setDoc(doc(aliceDb, 'users/alice/watchHistory', 'bad.id!'), validHistoryPayload('alice'))
  );
});
