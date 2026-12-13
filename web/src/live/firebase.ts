import { initializeApp } from 'firebase/app'
import {
    initializeAuth,
    browserLocalPersistence,
    indexedDBLocalPersistence,
    signInAnonymously,
} from 'firebase/auth'
import { getFirestore } from 'firebase/firestore'

// Public web app configuration shared with PeopleHub.
const FIREBASE_WEB_CONFIG = {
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
