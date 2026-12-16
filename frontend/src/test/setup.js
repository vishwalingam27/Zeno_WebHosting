import '@testing-library/jest-dom/vitest';
import { afterEach, vi } from 'vitest';
import { cleanup } from '@testing-library/react';

// jsdom does not implement scrolling; stub it so ScrollToTop is a no-op in tests.
Object.defineProperty(window, 'scrollTo', { value: vi.fn(), writable: true });

// Match the browser Clipboard API shape so copy buttons can be tested.
if (!navigator.clipboard) {
  Object.defineProperty(navigator, 'clipboard', {
    value: { writeText: vi.fn().mockResolvedValue(undefined) },
    configurable: true,
  });
}

afterEach(() => {
  cleanup();
  localStorage.clear();
});
