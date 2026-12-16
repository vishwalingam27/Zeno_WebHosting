import { useId, useRef, useState } from 'react';
import { FileArchive, UploadCloud, X } from 'lucide-react';
import { LIMITS } from '../../utils/constants';
import { formatBytes } from '../../utils/format';
import { validateZipFile } from '../../utils/validators';

/**
 * Drag-and-drop / click file picker for ZIP archives. Validates the extension
 * and size locally for instant feedback before handing the file to the parent.
 */
export function FileDropzone({ file, onFileSelect, disabled = false, error }) {
  const inputId = useId();
  const inputRef = useRef(null);
  const [dragActive, setDragActive] = useState(false);
  const [localError, setLocalError] = useState(null);
  const displayError = error || localError;

  const accept = (candidate) => {
    if (!candidate) return;
    const validationError = validateZipFile(candidate);
    if (validationError) {
      setLocalError(validationError);
      onFileSelect(null);
      return;
    }
    setLocalError(null);
    onFileSelect(candidate);
  };

  const handleInputChange = (event) => {
    const candidate = event.target.files?.[0];
    event.target.value = '';
    accept(candidate);
  };

  const handleDrop = (event) => {
    event.preventDefault();
    setDragActive(false);
    if (disabled) return;
    accept(event.dataTransfer?.files?.[0]);
  };

  const handleDragOver = (event) => {
    event.preventDefault();
    if (!disabled) setDragActive(true);
  };

  const removeFile = () => {
    setLocalError(null);
    onFileSelect(null);
  };

  return (
    <div>
      {!file ? (
        <div
          onDragOver={handleDragOver}
          onDragEnter={handleDragOver}
          onDragLeave={() => setDragActive(false)}
          onDrop={handleDrop}
          className={`rounded-xl border-2 border-dashed p-6 text-center transition-colors ${
            dragActive
              ? 'border-blue-400 bg-blue-50/60'
              : displayError
                ? 'border-red-300 bg-red-50/30'
                : 'border-slate-300/70 bg-zeno-surface hover:border-blue-300 hover:bg-slate-50/60'
          } ${disabled ? 'opacity-60' : ''}`}
        >
          <input
            ref={inputRef}
            id={inputId}
            type="file"
            accept=".zip,application/zip"
            className="sr-only"
            disabled={disabled}
            onChange={handleInputChange}
          />
          <UploadCloud aria-hidden="true" className="mx-auto h-8 w-8 text-slate-400" />
          <p className="mt-3 text-sm text-slate-600">
            <label
              htmlFor={inputId}
              className={`font-semibold text-blue-700 ${
                disabled ? '' : 'cursor-pointer hover:text-blue-800'
              }`}
            >
              Choose a ZIP file
            </label>{' '}
            or drag and drop it here
          </p>
          <p className="mt-1 text-xs leading-5 text-zeno-muted">
            ZIP only · up to {LIMITS.maxUploadLabel} · must contain{' '}
            <code className="rounded bg-slate-100 px-1 py-0.5 font-mono text-[11px] text-slate-600">
              index.html
            </code>{' '}
            at the top level
          </p>
        </div>
      ) : (
        <div className="flex items-center gap-3 rounded-xl border border-zeno-border bg-zeno-surface p-4">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
            <FileArchive aria-hidden="true" className="h-5 w-5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-medium text-zeno-ink">{file.name}</p>
            <p className="text-xs text-zeno-muted">{formatBytes(file.size)}</p>
          </div>
          <button
            type="button"
            onClick={removeFile}
            disabled={disabled}
            aria-label="Remove selected file"
            className="rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 disabled:cursor-not-allowed disabled:opacity-50"
          >
            <X aria-hidden="true" className="h-4 w-4" />
          </button>
        </div>
      )}
      {displayError ? (
        <p role="alert" className="mt-2 text-xs font-medium text-red-600">
          {displayError}
        </p>
      ) : null}
    </div>
  );
}
