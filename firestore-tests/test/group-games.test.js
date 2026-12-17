import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, doc, getDoc, getDocs, serverTimestamp, setDoc, setLogLevel,
  Timestamp, updateDoc, writeBatch,
} from 'firebase/firestore';

const gameId = 'c02dd078-6f02-4c23-bac4-01899a7c4560';
const root = 'groupGames/' + gameId;
const code = 'groupCodes/AB23XY';
const links = 'users/andrea/groupGameLinks/' + gameId;
const claims = root + '/lobby/claims';
const player = id => root + '/players/' + id;
const round = root + '/rounds/1';
const answer = id => round + '/answers/' + id;
const guess = id => round + '/guesses/' + id;
const results = root + '/results/final';
const stamp = serverTimestamp;
const input = value => ({ value, at: stamp() });
const get = (db, path) => getDoc(doc(db, path));
const list = (db, path) => getDocs(collection(db, path));
const put = (db, path, data) => setDoc(doc(db, path), data);
const change = (db, path, data) => updateDoc(doc(db, path), data);
const remove = (db, path) => deleteDoc(doc(db, path));
let env, owner, other, host, a, b, outsider, signedOut;

before(async () => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, 'Use firebase emulators:exec --only firestore');
  setLogLevel('silent');
  env = await initializeTestEnvironment({
    projectId: 'demo-peoplehub',
    firestore: { rules: await readFile(new URL('../../firestore.rules', import.meta.url), 'utf8') },
  });
});
beforeEach(async () => {
  await env.clearFirestore();
  const client = (uid, provider = 'anonymous') =>
    env.authenticatedContext(uid, { firebase: { sign_in_provider: provider } }).firestore();
  owner = client('andrea', 'google.com');
  other = client('other', 'google.com');
  host = client('controller');
  a = client('alice');
  b = client('bob');
  outsider = client('outsider');
  signedOut = env.unauthenticatedContext().firestore();
});
after(async () => env?.cleanup());

function create(db = owner, patch = {}) {
  const data = {
    game: 'questo_quello', ownerUid: 'andrea', controllerUid: null, code: 'AB23XY',
    roundCount: 2, openJoin: true, spicy: false, phase: 'lobby', phaseStartedAt: stamp(),
    createdAt: stamp(), expireAt: Timestamp.fromMillis(Date.now() + 86390000),
    round: 0, itemIds: [], optionCount: 0, protagonistId: null, guessStartedAt: null,
    endRequested: false, ...patch,
  };
  return writeBatch(db).set(doc(db, root), data)
    .set(doc(db, code), { gameId, expireAt: data.expireAt }).commit();
}

async function lobby(patch) {
  await create(owner, patch);
  await writeBatch(owner).set(doc(owner, claims), { byUid: {} })
    .set(doc(owner, player('p01')), { name: 'Ali', uid: null })
    .set(doc(owner, player('p02')), { name: 'Bob', uid: null }).commit();
  await change(owner, root, { controllerUid: 'controller' });
}

function join(db, uid, id, extra) {
  const batch = writeBatch(db).update(doc(db, claims), { ['byUid.' + uid]: id });
  if (extra) batch.set(doc(db, player(id)), { uid, ...extra });
  else batch.update(doc(db, player(id)), { uid });
  return batch.commit();
}

const advance = (phase, patch = {}) => change(host, root, { phase, phaseStartedAt: stamp(), ...patch });
const start = (optionCount = 2) => advance('answer', { round: 1, itemIds: ['qq-001', 'qq-146'], optionCount });
async function playing(game, count) {
  await lobby(game ? { game } : {});
  await join(a, 'alice', 'p01');
  await join(b, 'bob', 'p02');
  await start(count);
}
const seed = patch => env.withSecurityRulesDisabled(ctx => change(ctx.firestore(), root, patch));
const clean = db => writeBatch(db).delete(doc(db, code)).delete(doc(db, root)).commit();

it('only Google owner creates a bounded game with matching code', async () => {
  await assertFails(create(a, { ownerUid: 'alice' }));
  await assertFails(create(other));
  await assertFails(create(owner, { game: 'album' }));
  await assertFails(create(owner, { personId: 'secret' }));
  await assertFails(create(owner, { expireAt: Timestamp.fromMillis(Date.now() + 90000000) }));
  await assertSucceeds(create());
  await assertFails(create());
  await assertFails(put(other, 'groupCodes/ZZZZZZ', { gameId, expireAt: stamp() }));
  await assertFails(remove(owner, code));
  await assertFails(remove(owner, root));
  await assertFails(clean(other));
  await assertSucceeds(clean(owner));
});

it('allows lookup with auth, never lists games or codes, keeps users private', async () => {
  await lobby();
  for (const path of [code, root]) {
    await assertFails(get(signedOut, path));
    await assertSucceeds(get(a, path));
  }
  for (const path of ['groupGames', 'groupCodes']) {
    await assertFails(list(owner, path));
    await assertFails(list(a, path));
  }
  await assertSucceeds(put(owner, links, { personIds: { p01: 'private' } }));
  await assertSucceeds(get(owner, links));
  for (const db of [other, host, a]) {
    await assertFails(get(db, links));
    await assertFails(put(db, links, {}));
    await assertFails(remove(db, links));
  }
});

it('requires Google sign-in under users/{uid} and blocks anonymous uids even on their own path', async () => {
  const ownProfile = 'users/andrea/people/p1';
  const anonProfile = 'users/alice/people/p1';
  await env.withSecurityRulesDisabled(ctx => put(ctx.firestore(), anonProfile, { name: 'Seed' }));
  await assertSucceeds(put(owner, ownProfile, { name: 'Andrea' }));
  await assertSucceeds(get(owner, ownProfile));
  await assertSucceeds(list(owner, 'users/andrea/people'));
  await assertSucceeds(change(owner, ownProfile, { name: 'Andrea 2' }));
  await assertSucceeds(remove(owner, ownProfile));
  await assertFails(get(a, anonProfile));
  await assertFails(list(a, 'users/alice/people'));
  await assertFails(put(a, 'users/alice/people/p2', { name: 'Anon' }));
  await assertFails(change(a, anonProfile, { name: 'Edited' }));
  await assertFails(remove(a, anonProfile));
  await assertFails(get(signedOut, anonProfile));
  await assertFails(put(signedOut, 'users/alice/people/p2', { name: 'Out' }));
});

it('reserves the controller binding for owner and game progression for controller', async () => {
  await create();
  await put(owner, claims, { byUid: {} });
  await assertFails(change(a, root, { controllerUid: 'alice' }));
  await assertFails(change(other, root, { controllerUid: 'alice' }));
  await join(a, 'alice', 'p01', { name: 'Alice' });
  await assertFails(change(owner, root, { controllerUid: 'alice' }));
  await assertSucceeds(change(owner, root, { controllerUid: 'controller' }));
  await assertFails(change(owner, root, { controllerUid: 'bob' }));
  await assertFails(change(host, root, { ownerUid: 'controller' }));
  await assertFails(change(host, root, { openJoin: false }));
  await assertFails(advance('guess'));
  await assertFails(change(a, root, { phase: 'answer', phaseStartedAt: stamp(), round: 1,
    itemIds: ['qq-001', 'qq-146'], optionCount: 2 }));
  await assertSucceeds(start());
  await assertFails(join(b, 'bob', 'p02', { name: 'Late' }));
  await assertFails(clean(host));
});

it('serializes competing claims and forbids forged, partial and duplicate claims', async () => {
  await lobby({ openJoin: false });
  await assertSucceeds(list(a, root + '/players'));
  await assertFails(join(a, 'bob', 'p01'));
  await assertFails(join(a, 'alice', 'p01', { name: 'Rename' }));
  await assertFails(change(a, player('p01'), { uid: 'alice' }));
  await assertFails(change(a, claims, { 'byUid.alice': 'p01' }));
  await assertFails(join(host, 'controller', 'p01'));
  await assertFails(join(a, 'alice', 'p03', { name: 'Extra' }));
  const race = await Promise.allSettled([join(a, 'alice', 'p01'), join(b, 'bob', 'p01')]);
  assert.equal(race.filter(r => r.status === 'fulfilled').length, 1);
  const uid = (await get(owner, player('p01'))).data().uid;
  assert.deepEqual((await get(owner, claims)).data().byUid, { [uid]: 'p01' });
  await assertFails(join(uid === 'alice' ? a : b, uid, 'p02'));
  await assertFails(join(outsider, 'outsider', 'p01'));
  await assertFails(remove(outsider, player('p01')));
});

it('allows a new anonymous player only in a valid free slot', async () => {
  await lobby();
  for (const extra of [{ name: '  ' }, { name: 'a'.repeat(33) }, { name: 'Alice', personId: 'private' }]) {
    await assertFails(join(a, 'alice', 'p03', extra));
  }
  await assertFails(join(a, 'alice', 'host', { name: 'Alice' }));
  await assertFails(join(other, 'other', 'p03', { name: 'Alice' }));
  await assertSucceeds(join(a, 'alice', 'p03', { name: 'Alice' }));
  await assertFails(join(a, 'alice', 'p04', { name: 'Other' }));
  await start();
  await assertFails(join(b, 'bob', 'p02'));
});

it('enforces authorship, round, server time, phase and one submission per path', async () => {
  await playing();
  await assertFails(put(a, answer('p02'), input('a')));
  await assertFails(put(a, answer('host'), input('a')));
  await assertFails(put(host, answer('p01'), input('b')));
  await assertFails(put(outsider, answer('p03'), input('a')));
  await assertFails(put(a, root + '/rounds/2/answers/p01', input('a')));
  await assertFails(put(a, guess('p01'), input('a')));
  await assertFails(put(a, answer('p01'), input('c')));
  await assertFails(put(a, answer('p01'), { ...input('a'), at: Timestamp.fromMillis(0) }));
  await assertFails(put(a, answer('p01'), { ...input('a'), score: 9 }));
  await assertSucceeds(put(a, answer('p01'), input('a')));
  await assertFails(put(a, answer('p01'), input('b')));
  await assertSucceeds(put(host, answer('host'), input('a')));
  await assertSucceeds(get(a, answer('p01')));
  await assertSucceeds(list(host, round + '/answers'));
  await assertFails(list(owner, round + '/answers'));
  await assertFails(get(b, answer('p01')));
  await assertFails(list(b, round + '/answers'));
  await assertFails(get(a, round));
  await assertFails(advance('guess', { protagonistId: 'p02' }));
  await assertSucceeds(advance('guess', { protagonistId: 'p01' }));
  await assertFails(put(b, answer('p02'), input('a')));
  await assertFails(put(a, guess('p01'), input('b')));
  await assertFails(put(b, guess('host'), input('b')));
  await assertSucceeds(put(b, guess('p02'), input('b')));
  await assertSucceeds(put(host, guess('host'), input('a')));
  await assertFails(get(a, guess('host')));
});

for (const [game, valid, invalid] of [
  ['priorita', '2,0', ['0,0', '3,0', '2,3', '2', '1, 0']],
  ['indizi', '2', ['3', '02', 'a', 2]],
  ['regali', 'maybe', ['indiff', 'a']],
  ['piu_meno', 'indiff', ['maybe', 'più']],
]) {
  it('validates ' + game + ' codes with no phase timer, only expiry', async () => {
    await playing(game, 3);
    for (const value of invalid) await assertFails(put(a, answer('p01'), input(value)));
    await assertSucceeds(put(a, answer('p01'), input(valid)));
    await seed({ phaseStartedAt: Timestamp.fromMillis(Date.now() - 600000) });
    await assertSucceeds(put(b, answer('p02'), input(valid)));
    await advance('guess', { protagonistId: 'p01' });
    await assertSucceeds(put(b, guess('p02'), input(valid)));
    await seed({ phaseStartedAt: Timestamp.fromMillis(Date.now() - 600000) });
    await assertSucceeds(put(host, guess('host'), input(valid)));
    await assertFails(put(a, guess('p01'), input(valid)));
  });
}

const blankScores = Object.fromEntries(['host', 'p01', 'p02'].map(id =>
  [id, { delta: 0, total: 0, streak: 0 }]));

it('requires a published round, resumes after leaderboard and blocks new rounds on early end', async () => {
  await lobby({ roundCount: 5 });
  await join(a, 'alice', 'p01');
  await join(b, 'bob', 'p02');
  const itemIds = ['qq-001', 'qq-146', 'qq-003', 'qq-147', 'qq-005'];
  await advance('answer', { round: 1, itemIds, optionCount: 2 });
  for (let n = 1; n <= 3; n++) {
    await advance('reveal');
    const summary = { itemId: itemIds[n - 1], protagonistId: null, answers: {}, guesses: {}, scores: blankScores };
    const path = root + '/rounds/' + n;
    await assertFails(advance('answer', { round: n + 1 }));
    await assertFails(put(host, path, { ...summary, scores: {} }));
    await put(host, path, summary);
    if (n === 3) {
      await assertFails(advance('answer', { round: 4 }));
      await assertSucceeds(advance('leaderboard'));
    } else {
      await assertFails(advance('leaderboard'));
    }
    await assertSucceeds(advance('answer', { round: n + 1 }));
    await assertSucceeds(get(b, path));
  }
  await assertFails(put(b, answer('p02'), input('b')));
  const fourth = root + '/rounds/4';
  await assertSucceeds(put(b, fourth + '/answers/p02', input('b')));
  await assertSucceeds(advance('reveal', { endRequested: true }));
  await put(host, fourth, {
    itemId: itemIds[3], protagonistId: null, answers: { p02: (await get(host, fourth + '/answers/p02')).data() },
    guesses: {}, scores: blankScores,
  });
  await assertFails(advance('answer', { round: 5, endRequested: false }));
});

it('publishes the reveal to members and commits ended with final exactly once', async () => {
  await playing();
  await put(a, answer('p01'), input('a'));
  await advance('guess', { protagonistId: 'p01' });
  const guessStartedAt = (await get(host, root)).data().phaseStartedAt;
  const summary = {
    itemId: 'qq-001', protagonistId: 'p01', answers: { p01: (await get(host, answer('p01'))).data() },
    guesses: {}, scores: blankScores,
  };
  await assertFails(put(host, round, summary));
  await advance('reveal', { guessStartedAt });
  await assertFails(put(b, round, summary));
  await assertSucceeds(put(host, round, summary));
  await assertSucceeds(get(b, round));
  await assertFails(get(outsider, round));
  await assertFails(advance('ended'));
  const players = Object.fromEntries(['host', 'p01', 'p02'].map((id, i) => [id, {
    name: ['Andrea', 'Ali', 'Bob'][i], points: 0, rank: i + 1, knownBy: null, knows: null, twin: null,
    answers: id === 'p01' ? [{
      round: 1, itemId: 'qq-001', real: 'a', at: summary.answers.p01.at, guess: null, outcome: null,
    }] : [],
  }]));
  const awards = { contrarian: null, predictable: null, mysterious: null, fastest: null };
  const final = { game: 'questo_quello', endedAt: stamp(), players, awards, categories: [] };
  const end = db => writeBatch(db).set(doc(db, results), final)
    .update(doc(db, root), { phase: 'ended', phaseStartedAt: stamp(), endRequested: true }).commit();
  await assertFails(put(host, results, final));
  await assertFails(end(a));
  await assertSucceeds(end(host));
  await assertFails(end(host));
  await assertSucceeds(get(owner, results));
  await assertSucceeds(list(owner, round + '/answers'));
  await assertSucceeds(get(b, results));
  await assertFails(get(outsider, results));
  await assertFails(remove(host, results));
  await assertSucceeds(remove(owner, results));
});

it('denies all public reads and gameplay after expiry but permits blind owner cleanup', async () => {
  await playing();
  await put(a, answer('p01'), input('a'));
  const expired = { expireAt: Timestamp.fromMillis(1) };
  await seed(expired);
  await env.withSecurityRulesDisabled(ctx => change(ctx.firestore(), code, expired));
  for (const db of [owner, a, host]) {
    for (const path of [root, code, claims, player('p01'), answer('p01'), round, results]) {
      await assertFails(get(db, path));
    }
    await assertFails(list(db, root + '/players'));
    await assertFails(list(db, round + '/answers'));
  }
  await assertFails(put(b, answer('p02'), input('b')));
  await assertFails(advance('reveal'));
  await assertFails(remove(other, answer('p01')));
  const batch = writeBatch(owner);
  for (const path of [answer('p01'), answer('p02'), player('p01'), player('p02'), claims, round, results]) {
    batch.delete(doc(owner, path));
  }
  await assertSucceeds(batch.commit());
  await assertSucceeds(clean(owner));
});

it('supports a full lobby and atomic cancellation including the private link', async () => {
  await create();
  const ids = Array.from({ length: 19 }, (_, i) => 'p' + String(i + 1).padStart(2, '0'));
  const setup = writeBatch(owner).set(doc(owner, claims), { byUid: {} })
    .set(doc(owner, links), { stage: 'active' });
  for (const id of ids) setup.set(doc(owner, player(id)), { uid: null, name: 'Guest ' + id });
  await assertSucceeds(setup.commit());
  await assertFails(join(a, 'alice', 'p20', { name: 'Extra' }));
  await join(a, 'alice', 'p19');
  const cancel = writeBatch(owner);
  for (const path of [...ids.map(player), claims, links, code, root]) cancel.delete(doc(owner, path));
  await assertSucceeds(cancel.commit());
  await env.withSecurityRulesDisabled(async ctx => {
    const db = ctx.firestore();
    assert.equal((await list(db, root + '/players')).size, 0);
    for (const path of [claims, links, code, root]) assert.equal((await get(db, path)).exists(), false);
  });
});

it('supports an entire expired round of blind deletes with the root still present', async () => {
  await playing();
  await seed({ expireAt: Timestamp.fromMillis(1) });
  const batch = writeBatch(owner);
  for (let i = 0; i < 20; i++) {
    const id = i === 0 ? 'host' : 'p' + String(i).padStart(2, '0');
    batch.delete(doc(owner, answer(id))).delete(doc(owner, guess(id)));
  }
  await assertSucceeds(batch.delete(doc(owner, round)).commit());
});

it('rejects late inputs only after expireAt', async () => {
  await playing();
  await seed({ phaseStartedAt: Timestamp.fromMillis(Date.now() - 3600000) });
  await assertSucceeds(put(a, answer('p01'), input('a')));
  await seed({ expireAt: Timestamp.fromMillis(Date.now() - 1000) });
  await assertFails(put(b, answer('p02'), input('b')));
  await assertFails(put(host, answer('host'), input('a')));
});

it('accepts old games without the new fields and validates spicyOnly, voted and next on create', async () => {
  await assertFails(create(owner, { spicyOnly: true, spicy: false }));
  await assertFails(create(owner, { spicyOnly: 'yes', spicy: true }));
  await assertFails(create(owner, { voted: ['p01'] }));
  await assertFails(create(owner, { next: { gameId: 'c02dd078-6f02-4c23-bac4-01899a7c4561', code: 'CD45ZZ' } }));
  await assertSucceeds(create(owner, { spicyOnly: true, spicy: true, voted: [], next: null }));
  await clean(owner);
  await assertSucceeds(create(owner, { spicyOnly: false }));
  await clean(owner);
  await assertSucceeds(create());
});

it('lets only the controller publish who voted in answer and guess, reset on every transition', async () => {
  await lobby();
  await assertFails(change(host, root, { voted: [] }));
  await join(a, 'alice', 'p01');
  await join(b, 'bob', 'p02');
  await start();
  await assertFails(change(a, root, { voted: ['p01'] }));
  await assertFails(change(owner, root, { voted: ['p01'] }));
  await assertFails(change(host, root, { voted: ['p01'], round: 2 }));
  await assertFails(change(host, root, { voted: ['p01'], phaseStartedAt: stamp() }));
  await assertFails(change(host, root, { voted: 'p01' }));
  await assertFails(change(host, root, { voted: ['p01', 'p01'] }));
  await assertFails(change(host, root, { voted: ['alice'] }));
  await assertFails(change(host, root, { voted: [1] }));
  await put(a, answer('p01'), input('a'));
  await assertSucceeds(change(host, root, { voted: ['host', 'p01'] }));
  await assertFails(advance('guess', { protagonistId: 'p01' }));
  await assertFails(advance('guess', { protagonistId: 'p01', voted: ['p01'] }));
  await assertSucceeds(advance('guess', { protagonistId: 'p01', voted: [] }));
  await assertSucceeds(change(host, root, { voted: ['p02'] }));
  await assertSucceeds(advance('reveal', { guessStartedAt: (await get(host, root)).data().phaseStartedAt, voted: [] }));
  await assertFails(change(host, root, { voted: [] }));
});

const nextGame = { gameId: 'c02dd078-6f02-4c23-bac4-01899a7c4561', code: 'CD45ZZ' };

it('lets the owner link the rematch once, only in ended', async () => {
  await playing();
  await assertFails(change(owner, root, { next: nextGame }));
  await seed({ phase: 'ended' });
  for (const bad of [
    { gameId: 'nope', code: 'CD45ZZ' },
    { gameId: gameId, code: 'CD45ZZ' },
    { gameId: nextGame.gameId.toUpperCase(), code: 'CD45ZZ' },
    { gameId: nextGame.gameId, code: 'CD45Z1' },
    { gameId: nextGame.gameId, code: 'cd45zz' },
    { gameId: nextGame.gameId },
    { ...nextGame, extra: 1 },
    'CD45ZZ',
  ]) await assertFails(change(owner, root, { next: bad }));
  await assertFails(change(owner, root, { next: nextGame, openJoin: false }));
  await assertFails(change(host, root, { next: nextGame }));
  await assertFails(change(a, root, { next: nextGame }));
  await assertFails(change(other, root, { next: nextGame }));
  await assertSucceeds(change(owner, root, { next: nextGame }));
  await assertFails(change(owner, root, { next: { ...nextGame, code: 'EF67ZZ' } }));
  await assertFails(change(owner, root, { next: null }));
  assert.deepEqual((await get(a, root)).data().next, nextGame);
});

it('lets the owner create a rematch with pre-claimed seats coherent with claims', async () => {
  await create();
  const seats = (byUid, players) => {
    const batch = writeBatch(owner).set(doc(owner, claims), { byUid });
    for (const [id, data] of Object.entries(players)) batch.set(doc(owner, player(id)), data);
    return batch.commit();
  };
  await assertFails(seats({ alice: 'p01', bob: 'p01' }, { p01: { name: 'Ali', uid: 'alice' } }));
  await assertFails(seats({ alice: 'host' }, {}));
  await assertFails(seats({ alice: 'p20' }, {}));
  await assertFails(seats({ alice: 1 }, {}));
  await assertFails(seats({ alice: 'p01' }, { p01: { name: 'Ali', uid: 'bob' } }));
  await assertFails(seats({ alice: 'p01' }, { p02: { name: 'Ali', uid: 'alice' } }));
  await assertFails(put(owner, player('p01'), { name: 'Ali', uid: 'alice' }));
  await assertSucceeds(seats({ alice: 'p01', bob: 'p02' }, {
    p01: { name: 'Ali', uid: 'alice' }, p02: { name: 'Bob', uid: 'bob' }, p03: { name: 'Cleo', uid: null },
  }));
  await assertFails(put(owner, player('p04'), { name: 'Dan', uid: 'outsider' }));
  await assertFails(change(owner, root, { controllerUid: 'alice' }));
  await assertSucceeds(change(owner, root, { controllerUid: 'controller' }));
  await assertFails(join(a, 'alice', 'p03'));
  await assertFails(join(outsider, 'outsider', 'p01'));
  await assertSucceeds(join(outsider, 'outsider', 'p03'));
  await start();
  await assertSucceeds(put(a, answer('p01'), input('a')));
  await assertSucceeds(put(b, answer('p02'), input('b')));
  await assertFails(put(a, answer('p02'), input('a')));
  await advance('guess', { protagonistId: 'p01' });
  await assertSucceeds(put(b, guess('p02'), input('a')));
  await advance('reveal', { guessStartedAt: (await get(host, root)).data().phaseStartedAt });
  const scores = Object.fromEntries(['host', 'p01', 'p02', 'p03'].map(id => [id, { delta: 0, total: 0, streak: 0 }]));
  await assertSucceeds(put(host, round, {
    itemId: 'qq-001', protagonistId: 'p01', answers: {}, guesses: {}, scores,
  }));
  await assertSucceeds(get(a, round));
  await assertSucceeds(get(b, round));
  const final = {
    game: 'questo_quello', endedAt: stamp(), awards: {}, categories: [],
    players: Object.fromEntries(Object.keys(scores).map(id => [id, { name: id }])),
  };
  await assertSucceeds(writeBatch(host).set(doc(host, results), final)
    .update(doc(host, root), { phase: 'ended', phaseStartedAt: stamp(), endRequested: true }).commit());
  await assertSucceeds(get(a, results));
  await assertFails(get(other, results));
});

it('rejects pre-claimed seats that include the bound controller', async () => {
  await create();
  await seed({ controllerUid: 'controller' });
  await assertFails(put(owner, claims, { byUid: { controller: 'p01' } }));
  await assertSucceeds(put(owner, claims, { byUid: { alice: 'p01' } }));
});
