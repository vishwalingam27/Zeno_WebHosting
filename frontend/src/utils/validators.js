import { LIMITS, SLUG_PATTERN } from './constants';

/**
 * Client-side validation rules that mirror the backend constraints. They exist
 * purely for fast feedback; the server re-validates everything.
 */

export const PASSWORD_RULES = [
  {
    id: 'length',
    label: '8–64 characters',
    test: (value) => value.length >= 8 && value.length <= 64,
  },
  {
    id: 'upper',
    label: 'One uppercase letter',
    test: (value) => /\p{Lu}/u.test(value),
  },
  {
    id: 'lower',
    label: 'One lowercase letter',
    test: (value) => /\p{Ll}/u.test(value),
  },
  {
    id: 'digit',
    label: 'One number',
    test: (value) => /\p{Nd}/u.test(value),
  },
  {
    id: 'special',
    label: 'One special character',
    test: (value) => /[^\p{L}\p{N}\s]/u.test(value),
  },
];

export const PASSWORD_MESSAGE =
  'Password must be 8–64 characters with an uppercase letter, a lowercase letter, a number and a special character.';

export function evaluatePassword(password) {
  const value = password || '';
  return PASSWORD_RULES.map((rule) => ({ id: rule.id, label: rule.label, met: rule.test(value) }));
}

export function isStrongPassword(password) {
  const value = password || '';
  return PASSWORD_RULES.every((rule) => rule.test(value));
}

export function validateFullName(value) {
  const raw = value ?? '';
  if (!raw.trim()) return 'Full name is required.';
  if (raw.length < 2 || raw.length > 100) return 'Full name must be between 2 and 100 characters.';
  if (!/^[\p{L}\p{M}][\p{L}\p{M} .'-]*$/u.test(raw)) {
    return 'Full name may only contain letters, spaces, apostrophes, hyphens and periods.';
  }
  return true;
}

export function validateUsername(value) {
  const raw = (value ?? '').trim();
  if (!raw) return 'Username is required.';
  if (!/^[A-Za-z][A-Za-z0-9_]{2,29}$/.test(raw)) {
    return 'Username must be 3–30 characters, start with a letter and use only letters, numbers and underscores.';
  }
  return true;
}

export function validateEmail(value) {
  const raw = (value ?? '').trim();
  if (!raw) return 'Email is required.';
  if (raw.length > 254) return 'Email must be at most 254 characters.';
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(raw)) return 'Enter a valid email address.';
  return true;
}

export function validatePassword(value) {
  const raw = value ?? '';
  if (!raw) return 'Password is required.';
  if (!isStrongPassword(raw)) return PASSWORD_MESSAGE;
  return true;
}

export function validateProjectName(value) {
  const trimmed = (value ?? '').trim();
  if (!trimmed) return 'Project name is required.';
  if (trimmed.length < 2 || trimmed.length > 80) {
    return 'Project name must be between 2 and 80 characters.';
  }
  return true;
}

export function validateProjectSlug(value, { optional = true } = {}) {
  const raw = (value ?? '').trim().toLowerCase();
  if (!raw) return optional ? true : 'Slug is required.';
  if (!SLUG_PATTERN.test(raw)) {
    return 'Slug must be 3–60 characters using letters, numbers and hyphens, starting and ending with a letter or number.';
  }
  return true;
}

export function validateDescription(value) {
  const raw = (value ?? '').trim();
  if (raw.length > 500) return 'Description must be at most 500 characters.';
  return true;
}

/**
 * Returns an error message when the selected file is not an acceptable ZIP
 * candidate, or null when it passes the local checks.
 */
export function validateZipFile(file) {
  if (!file) return 'Choose a ZIP file to upload.';
  if (!/\.zip$/i.test(file.name || '')) return 'Only .zip archives are accepted.';
  if (file.size === 0) return 'The selected file is empty.';
  if (file.size > LIMITS.maxUploadBytes) {
    return `The file is too large. The maximum size is ${LIMITS.maxUploadLabel}.`;
  }
  return null;
}
