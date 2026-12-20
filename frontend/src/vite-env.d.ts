/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Origin of the API in production builds, without a trailing slash. Unset in development. */
  readonly VITE_API_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
