/**
 * Shared constants for the Project Zeno frontend.
 */

export const DEPLOYMENT_STATUS = {
  UPLOADING: 'UPLOADING',
  VALIDATING: 'VALIDATING',
  EXTRACTING: 'EXTRACTING',
  DEPLOYING: 'DEPLOYING',
  PUBLISHED: 'PUBLISHED',
  FAILED: 'FAILED',
};

export const IN_PROGRESS_STATUSES = [
  DEPLOYMENT_STATUS.UPLOADING,
  DEPLOYMENT_STATUS.VALIDATING,
  DEPLOYMENT_STATUS.EXTRACTING,
  DEPLOYMENT_STATUS.DEPLOYING,
];

export const TERMINAL_STATUSES = [DEPLOYMENT_STATUS.PUBLISHED, DEPLOYMENT_STATUS.FAILED];

export function isTerminalStatus(status) {
  return TERMINAL_STATUSES.includes(status);
}

export function isInProgressStatus(status) {
  return IN_PROGRESS_STATUSES.includes(status);
}

/**
 * Display metadata for every deployment status. Tones map onto the Badge
 * component variants.
 */
export const STATUS_META = {
  UPLOADING: {
    label: 'Uploading',
    tone: 'blue',
    description: 'Your archive has been received and is queued for processing.',
  },
  VALIDATING: {
    label: 'Validating',
    tone: 'blue',
    description: 'Inspecting archive structure, file types and size limits.',
  },
  EXTRACTING: {
    label: 'Extracting',
    tone: 'blue',
    description: 'Extracting the verified files into an isolated staging area.',
  },
  DEPLOYING: {
    label: 'Deploying',
    tone: 'blue',
    description: 'Publishing the verified files as a new immutable release.',
  },
  PUBLISHED: {
    label: 'Published',
    tone: 'green',
    description: 'Your website is live.',
  },
  FAILED: {
    label: 'Failed',
    tone: 'red',
    description: 'The deployment did not complete.',
  },
};

/** Ordered pipeline steps shown on the upload page. */
export const PIPELINE_STEPS = [
  DEPLOYMENT_STATUS.UPLOADING,
  DEPLOYMENT_STATUS.VALIDATING,
  DEPLOYMENT_STATUS.EXTRACTING,
  DEPLOYMENT_STATUS.DEPLOYING,
  DEPLOYMENT_STATUS.PUBLISHED,
];

/** Server-enforced archive limits, mirrored for fast client-side feedback. */
export const LIMITS = {
  maxUploadBytes: 10 * 1024 * 1024,
  maxUploadLabel: '10 MB',
  maxExtractedLabel: '50 MB',
  maxFileCount: 500,
  maxArchiveDepth: 10,
  acceptedExtension: '.zip',
};

export const STORAGE_KEYS = {
  token: 'zeno.token',
  user: 'zeno.user',
};

export const ROUTES = {
  home: '/',
  login: '/login',
  register: '/register',
  dashboard: '/dashboard',
  upload: '/upload',
  websites: '/websites',
  websiteDetails: (id) => `/websites/${id}`,
  settings: '/settings',
};

export const DEFAULT_PAGE_SIZE = 12;

export const STATUS_FILTER_OPTIONS = [
  { value: 'ALL', label: 'All statuses' },
  { value: DEPLOYMENT_STATUS.PUBLISHED, label: 'Published' },
  { value: DEPLOYMENT_STATUS.FAILED, label: 'Failed' },
  { value: DEPLOYMENT_STATUS.UPLOADING, label: 'Uploading' },
  { value: DEPLOYMENT_STATUS.VALIDATING, label: 'Validating' },
  { value: DEPLOYMENT_STATUS.EXTRACTING, label: 'Extracting' },
  { value: DEPLOYMENT_STATUS.DEPLOYING, label: 'Deploying' },
];

export const SORT_OPTIONS = [
  { value: 'updatedAt,desc', label: 'Recently updated' },
  { value: 'createdAt,desc', label: 'Newest first' },
  { value: 'name,asc', label: 'Name A-Z' },
  { value: 'name,desc', label: 'Name Z-A' },
];

/** Polling intervals for deployment progress. */
export const STATUS_POLL_INTERVAL_MS = 1200;
export const DETAILS_POLL_INTERVAL_MS = 1500;
export const SEARCH_DEBOUNCE_MS = 350;

export const SLUG_PATTERN = /^[a-z0-9][a-z0-9-]{1,58}[a-z0-9]$/;
