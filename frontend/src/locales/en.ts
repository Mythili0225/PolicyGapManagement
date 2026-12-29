import type ja from './ja'

const en: typeof ja = {
  app: {
    title: 'Security Policy Gap Analysis System',
  },
  language: {
    switch: '日本語',
  },
  loading: 'Loading…',
  role: {
    SECURITY_OFFICER: 'Security Officer',
  },
  signIn: {
    title: 'Sign in',
    headline: 'Customer security compliance',
    summary: 'Review a laptop transfer from assessment through correction and approval.',
    instruction: 'Use your Security Officer account.',
    loginName: 'Login ID',
    loginNameRequired: 'Enter your login ID.',
    password: 'Password',
    passwordRequired: 'Enter your password.',
    showPassword: 'Show password',
    hidePassword: 'Hide password',
    submit: 'Sign in',
    pending: 'Signing in…',
  },
  signOut: 'Sign out',
  dashboard: {
    title: 'Dashboard',
    signedInAs: 'Signed in as',
    underDevelopment: 'The dashboard is under development.',
  },
  // M01 to M11 are the message keys of the backend.
  failure: {
    M01: 'Sign-in failed or your session expired. Sign in again.',
    M02: 'You cannot perform this action. Reload the page and try again.',
    M06: 'Check your input.',
    M11: 'An unexpected server error occurred. Try again shortly. If it continues, give the error ID to your administrator.',
    timeout: 'The server did not respond in time. Try again shortly.',
    unreachable: 'The server cannot be reached. Try again shortly.',
    unexpected: 'The server sent an unexpected response. Try again shortly.',
    traceId: 'Error ID',
  },
  setup: {
    heading: 'Development setup check',
    description: 'A temporary screen used until the business screens are built.',
  },
  backend: {
    label: 'Backend connection',
    test: 'Test connection',
    checkedAt: 'Last checked',
    state: {
      idle: 'Not checked',
      checking: 'Checking…',
      up: 'Connected',
      unhealthy: 'Unhealthy',
      failed: 'Cannot connect',
    },
    detail: {
      up: 'The backend is running normally (UP).',
      unhealthy: 'The backend responded but is not healthy. Check the database.',
      timeout: 'The backend did not respond in time. Try again shortly.',
      unreachable:
        'The backend cannot be reached. Check that it is running on port 8081, then try again.',
      unexpected: 'The response was not what we expected. Check the backend configuration.',
    },
  },
}

export default en
