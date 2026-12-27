import type ja from './ja'

const en: typeof ja = {
  app: {
    title: 'Security Policy Gap Analysis System',
  },
  language: {
    switch: '日本語',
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
