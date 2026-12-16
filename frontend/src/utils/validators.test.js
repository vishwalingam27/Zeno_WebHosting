import { describe, expect, it } from 'vitest';
import {
  evaluatePassword,
  isStrongPassword,
  validateDescription,
  validateEmail,
  validateFullName,
  validatePassword,
  validateProjectName,
  validateProjectSlug,
  validateUsername,
  validateZipFile,
} from './validators';

describe('password policy', () => {
  it('accepts passwords that meet every rule', () => {
    expect(isStrongPassword('Str0ng!Pass')).toBe(true);
    expect(validatePassword('Str0ng!Pass')).toBe(true);
  });

  it('rejects passwords missing a requirement', () => {
    expect(isStrongPassword('Sh0rt!A')).toBe(false);
    expect(isStrongPassword('alllowercase1!')).toBe(false);
    expect(isStrongPassword('ALLUPPERCASE1!')).toBe(false);
    expect(isStrongPassword('NoDigitsHere!')).toBe(false);
    expect(isStrongPassword('NoSpecial123')).toBe(false);
    expect(isStrongPassword(`${'A'.repeat(64)}1!a`)).toBe(false);
  });

  it('reports each rule for the live checklist', () => {
    const checks = evaluatePassword('Ab1!');
    expect(checks.map((check) => [check.id, check.met])).toEqual([
      ['length', false],
      ['upper', true],
      ['lower', true],
      ['digit', true],
      ['special', true],
    ]);
  });
});

describe('field validators', () => {
  it('validates full names', () => {
    expect(validateFullName('Ada Lovelace')).toBe(true);
    expect(validateFullName("Seán O'Brien")).toBe(true);
    expect(validateFullName(' ')).toBe('Full name is required.');
    expect(validateFullName('A')).toMatch(/between 2 and 100/);
    expect(validateFullName('Ada 2')).toMatch(/letters/);
  });

  it('validates usernames', () => {
    expect(validateUsername('ada_lovelace')).toBe(true);
    expect(validateUsername('1ada')).toMatch(/must be 3–30/);
    expect(validateUsername('ab')).toMatch(/must be 3–30/);
    expect(validateUsername('ada-lovelace')).toMatch(/must be 3–30/);
    expect(validateUsername('')).toBe('Username is required.');
  });

  it('validates emails', () => {
    expect(validateEmail('ada@example.com')).toBe(true);
    expect(validateEmail('not-an-email')).toBe('Enter a valid email address.');
    expect(validateEmail('')).toBe('Email is required.');
  });

  it('validates project metadata', () => {
    expect(validateProjectName('My site')).toBe(true);
    expect(validateProjectName(' ')).toBe('Project name is required.');
    expect(validateProjectName('x')).toMatch(/between 2 and 80/);

    expect(validateProjectSlug('my-site')).toBe(true);
    expect(validateProjectSlug('')).toBe(true);
    expect(validateProjectSlug('', { optional: false })).toBe('Slug is required.');
    expect(validateProjectSlug('-bad')).toMatch(/Slug must be/);
    expect(validateProjectSlug('ab')).toMatch(/Slug must be/);

    expect(validateDescription('A short description')).toBe(true);
    expect(validateDescription('x'.repeat(501))).toMatch(/at most 500/);
  });
});

describe('validateZipFile', () => {
  it('accepts a reasonable zip archive', () => {
    expect(validateZipFile({ name: 'site.zip', size: 1000 })).toBeNull();
    expect(validateZipFile({ name: 'SITE.ZIP', size: 1000 })).toBeNull();
  });

  it('rejects missing, non-zip, empty or oversized files', () => {
    expect(validateZipFile(null)).toBe('Choose a ZIP file to upload.');
    expect(validateZipFile({ name: 'site.tar', size: 1000 })).toBe('Only .zip archives are accepted.');
    expect(validateZipFile({ name: 'site.zip', size: 0 })).toBe('The selected file is empty.');
    expect(validateZipFile({ name: 'site.zip', size: 11 * 1024 * 1024 })).toMatch(/too large/);
  });
});
