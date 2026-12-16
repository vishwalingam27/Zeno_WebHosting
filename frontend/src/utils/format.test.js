import { describe, expect, it } from 'vitest';
import {
  formatBytes,
  formatDate,
  formatDateTime,
  formatNumber,
  formatRelativeTime,
  getInitials,
  hostedUrl,
  slugify,
} from './format';

describe('slugify', () => {
  it('normalizes names the same way the backend does', () => {
    expect(slugify('My Portfolio Site!')).toBe('my-portfolio-site');
    expect(slugify('  Café   déjà vu  ')).toBe('cafe-deja-vu');
    expect(slugify('A'.repeat(80))).toBe('a'.repeat(50));
  });

  it('falls back to "site" when nothing usable remains', () => {
    expect(slugify('')).toBe('site');
    expect(slugify('***')).toBe('site');
    expect(slugify('ab')).toBe('site');
  });
});

describe('formatBytes', () => {
  it('formats byte counts across units', () => {
    expect(formatBytes(0)).toBe('0 B');
    expect(formatBytes(512)).toBe('512 B');
    expect(formatBytes(2048)).toBe('2 KB');
    expect(formatBytes(1536)).toBe('1.5 KB');
    expect(formatBytes(15 * 1024 * 1024)).toBe('15 MB');
    expect(formatBytes(2.5 * 1024 * 1024 * 1024)).toBe('2.5 GB');
  });

  it('returns a dash for missing values', () => {
    expect(formatBytes(null)).toBe('—');
    expect(formatBytes(undefined)).toBe('—');
  });
});

describe('formatRelativeTime', () => {
  const now = Date.parse('2026-06-10T12:00:00Z');

  it('describes recent timestamps in words', () => {
    expect(formatRelativeTime('2026-06-10T11:59:40Z', now)).toBe('just now');
    expect(formatRelativeTime('2026-06-10T11:55:00Z', now)).toBe('5 minutes ago');
    expect(formatRelativeTime('2026-06-10T11:00:00Z', now)).toBe('1 hour ago');
    expect(formatRelativeTime('2026-06-08T12:00:00Z', now)).toBe('2 days ago');
  });

  it('falls back to an absolute date for old or invalid values', () => {
    expect(formatRelativeTime('2026-01-01T12:00:00Z', now)).toMatch(/2026/);
    expect(formatRelativeTime(null, now)).toBe('—');
  });
});

describe('date and misc formatters', () => {
  it('formats dates and returns a dash for invalid input', () => {
    expect(formatDate('2026-01-15T10:00:00Z')).toMatch(/2026/);
    expect(formatDateTime('not-a-date')).toBe('—');
    expect(formatDate(null)).toBe('—');
  });

  it('formats numbers and derives initials', () => {
    expect(formatNumber(12345)).toBe('12,345');
    expect(formatNumber(null)).toBe('0');
    expect(getInitials('Ada Lovelace')).toBe('AL');
    expect(getInitials('Prince')).toBe('PR');
    expect(getInitials('')).toBe('?');
  });
});

describe('hostedUrl', () => {
  it('prefixes relative site paths with the API origin', () => {
    expect(hostedUrl('/sites/ada/portfolio/')).toBe('http://localhost:8080/sites/ada/portfolio/');
    expect(hostedUrl('https://cdn.example.com/site/')).toBe('https://cdn.example.com/site/');
    expect(hostedUrl('')).toBe('');
  });
});
