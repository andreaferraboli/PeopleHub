import { getApps, initializeApp } from 'firebase/app'
import {
    getAuth,
    initializeAuth,
    browserLocalPersistence,
    indexedDBLocalPersistence,
    signInAnonymously,
} from 'firebase/auth'
import { getFirestore, type Firestore } from 'firebase/firestore'

// Public web app configuration shared with PeopleHub.
export const FIREBASE_WEB_CONFIG = {
    apiKey: 'AIzaSyAatfcd1vJSQtDpA85SyKOI-sKfz3OMTlk',
    authDomain: 'peoplehub-af26.firebaseapp.com',
    projectId: 'peoplehub-af26',
    appId: '1:205831119141:web:bb3f1bccfdfadc9c4e7acc',
}

const app = initializeApp(FIREBASE_WEB_CONFIG)
const auth = initializeAuth(app, { persistence: [indexedDBLocalPersistence, browserLocalPersistence] })

async function session() {
    await auth.authStateReady()
    const user = auth.currentUser ?? (await signInAnonymously(auth)).user
    if (!user.isAnonymous) throw new Error('Expected anonymous game session')
    return { db: getFirestore(app), uid: user.uid }
}

// One anonymous identity even when StrictMode mounts twice.
let pending: ReturnType<typeof session> | undefined
export function connect() {
    return (pending ??= session().catch((error) => {
        pending = undefined
        throw error
    }))
}

// Test sessions: every bot is a named app with its own anonymous Auth, kept in IndexedDB so a
// reload of the WebView finds the same uid and the claim transaction returns the same seat.
const bots = new Map<string, Promise<{ db: Firestore; uid: string }>>()
async function botSession(pid: string) {
    const name = 'peoplehub-bot-' + pid
    const existing = getApps().find((a) => a.name === name)
    const botApp = existing ?? initializeApp(FIREBASE_WEB_CONFIG, name)
    // initializeAuth may run only once per app: a retry after a failed sign-in reuses it.
    const botAuth = existing
        ? getAuth(botApp)
        : initializeAuth(botApp, { persistence: [indexedDBLocalPersistence, browserLocalPersistence] })
    await botAuth.authStateReady()
    const user = botAuth.currentUser ?? (await signInAnonymously(botAuth)).user
    return { db: getFirestore(botApp), uid: user.uid }
}
export function botApp(pid: string) {
    let pending = bots.get(pid)
    if (!pending) {
        pending = botSession(pid).catch((error) => {
            bots.delete(pid)
            throw error
        })
        bots.set(pid, pending)
    }
    return pending
}
