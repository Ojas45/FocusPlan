import { deleteApp, getApps, initializeApp } from 'firebase/app'
import {
  browserPopupRedirectResolver,
  createUserWithEmailAndPassword,
  deleteUser,
  GoogleAuthProvider,
  initializeAuth,
  inMemoryPersistence,
  sendEmailVerification,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  type Auth,
} from 'firebase/auth'
import type { FirebaseConfig } from '../api/auth'

/**
 * The only file that touches the Firebase SDK, loaded on demand by `getFirebase`. Firebase proves who someone is; our
 * own API then issues the session. Nothing of Firebase's is kept in the browser: its state lives in memory only.
 */
export function connect(config: FirebaseConfig) {
  for (const app of getApps()) void deleteApp(app)
  const app = initializeApp({
    apiKey: config.apiKey,
    projectId: config.projectId,
    authDomain: `${config.projectId}.firebaseapp.com`,
  })
  const auth: Auth = initializeAuth(app, {
    persistence: inMemoryPersistence,
    popupRedirectResolver: browserPopupRedirectResolver,
  })
  auth.useDeviceLanguage()

  function current() {
    if (!auth.currentUser) throw new Error('Not signed in to Firebase')
    return auth.currentUser
  }
  /** The link in Firebase's emails leads back to our login page. */
  const backToUs = () => ({ url: `${window.location.origin}/login` })

  return {
    async signUp(email: string, password: string): Promise<void> {
      await createUserWithEmailAndPassword(auth, email, password)
    },
    async signIn(email: string, password: string): Promise<void> {
      await signInWithEmailAndPassword(auth, email, password)
    },
    async signInWithGoogle(): Promise<void> {
      const google = new GoogleAuthProvider()
      google.setCustomParameters({ prompt: 'select_account' })
      await signInWithPopup(auth, google)
    },
    async sendConfirmation(): Promise<void> {
      await sendEmailVerification(current(), backToUs())
    },
    /** Asks Firebase again, since the link may have been opened on another device. */
    async isConfirmed(): Promise<boolean> {
      if (!current().emailVerified) await current().reload()
      return current().emailVerified
    },
    /** A new token, so it carries an email confirmed moments ago. */
    token: (): Promise<string> => current().getIdToken(true),
    async sendPasswordReset(email: string): Promise<void> {
      await sendPasswordResetEmail(auth, email, backToUs())
    },
    /** Removes the person's sign-in from Firebase. */
    remove: (): Promise<void> => deleteUser(current()),
    signOut: (): Promise<void> => signOut(auth),
  }
}

export type Firebase = ReturnType<typeof connect>
