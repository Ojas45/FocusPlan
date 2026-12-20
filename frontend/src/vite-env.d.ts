/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Origin of the API in production builds, without a trailing slash. Unset in development. */
  readonly VITE_API_URL?: string
  /** Optional email shown on the privacy page for privacy questions. */
  readonly VITE_CONTACT_EMAIL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
