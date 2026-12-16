import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { useNavigate } from 'react-router-dom';
import { Check, KeyRound, LogOut, ShieldCheck } from 'lucide-react';
import { PageHeader } from '../components/common/PageHeader';
import { Alert } from '../components/ui/Alert';
import { Badge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { TextField } from '../components/ui/TextField';
import { useAuth } from '../hooks/useAuth';
import { useToast } from '../hooks/useToast';
import { getApiError } from '../services/api';
import { authService } from '../services/authService';
import { ROUTES } from '../utils/constants';
import { formatDate, getInitials } from '../utils/format';
import { evaluatePassword, isStrongPassword, PASSWORD_MESSAGE } from '../utils/validators';

const PASSWORD_FIELDS = ['currentPassword', 'newPassword'];

/**
 * Profile and security settings: read-only account summary, sign-out and the
 * change-password form. Changing the password invalidates every existing
 * session, so the user is returned to the sign-in page afterwards.
 */
export default function ProfileSettingsPage() {
  const { user, logout, clearSession } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();
  const [formError, setFormError] = useState(null);
  const [signingOut, setSigningOut] = useState(false);

  const {
    register,
    handleSubmit,
    control,
    setError,
    reset,
    formState: { errors, isSubmitting },
  } = useForm({
    defaultValues: { currentPassword: '', newPassword: '', confirmPassword: '' },
  });

  const newPasswordValue = useWatch({ control, name: 'newPassword' });
  const checks = evaluatePassword(newPasswordValue);

  const onSubmit = async (values) => {
    setFormError(null);
    try {
      await authService.changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      reset();
      toast.success('Your password was changed. Sign in again with your new password.');
      clearSession();
      navigate(ROUTES.login, { replace: true, state: { reason: 'password-changed' } });
    } catch (error) {
      const apiError = getApiError(error);
      let mapped = 0;
      if (apiError.fieldErrors) {
        PASSWORD_FIELDS.forEach((field) => {
          if (apiError.fieldErrors[field]) {
            mapped += 1;
            setError(field, { type: 'server', message: apiError.fieldErrors[field] });
          }
        });
      }
      if (apiError.fieldErrors?.confirmPassword) {
        mapped += 1;
        setError('confirmPassword', {
          type: 'server',
          message: apiError.fieldErrors.confirmPassword,
        });
      }
      if (apiError.status === 429 && apiError.retryAfter != null) {
        setFormError(`${apiError.message} Try again in ${apiError.retryAfter} seconds.`);
      } else if (mapped === 0) {
        setFormError(apiError.message);
      }
    }
  };

  const handleSignOut = async () => {
    setSigningOut(true);
    try {
      await logout();
      toast.info('You have been signed out.');
      navigate(ROUTES.home, { replace: true });
    } finally {
      setSigningOut(false);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Account"
        title="Profile & settings"
        description="Review your account information and keep your password up to date."
      />

      <div className="grid gap-5 lg:grid-cols-[minmax(0,21rem)_minmax(0,1fr)]">
        <Card className="p-5 sm:p-6">
          <div className="flex items-center gap-4">
            <span
              aria-hidden="true"
              className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-zeno-accent text-base font-semibold text-black"
            >
              {getInitials(user?.fullName || user?.username)}
            </span>
            <div className="min-w-0">
              <p className="truncate text-base font-semibold text-zeno-ink">{user?.fullName}</p>
              <p className="truncate text-sm text-zeno-muted">@{user?.username}</p>
            </div>
          </div>

          <dl className="mt-6 space-y-4 text-sm">
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">Email</dt>
              <dd className="mt-1 break-all text-slate-700">{user?.email}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">Role</dt>
              <dd className="mt-1">
                <Badge tone={user?.role === 'ADMIN' ? 'blue' : 'neutral'}>
                  {user?.role === 'ADMIN' ? 'Administrator' : 'Member'}
                </Badge>
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Member since
              </dt>
              <dd className="mt-1 text-slate-700">{formatDate(user?.createdAt)}</dd>
            </div>
          </dl>

          <div className="mt-6 border-t border-zeno-border pt-5">
            <Button
              variant="secondary"
              fullWidth
              icon={LogOut}
              loading={signingOut}
              onClick={handleSignOut}
            >
              Sign out
            </Button>
          </div>
        </Card>

        <div className="space-y-5">
          <Card className="p-5 sm:p-6">
            <div className="flex items-start gap-3">
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
                <KeyRound aria-hidden="true" className="h-4 w-4" />
              </span>
              <div>
                <h2 className="text-base font-semibold text-zeno-ink">Change password</h2>
                <p className="mt-0.5 text-sm text-zeno-muted">
                  For your security, changing your password signs out every active session,
                  including this one.
                </p>
              </div>
            </div>

            {formError ? (
              <Alert variant="error" className="mt-5">
                {formError}
              </Alert>
            ) : null}

            <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-6 space-y-4">
              <TextField
                label="Current password"
                id="settings-current-password"
                type="password"
                autoComplete="current-password"
                required
                error={errors.currentPassword?.message}
                {...register('currentPassword', {
                  validate: (value) => (value ? true : 'Enter your current password.'),
                })}
              />
              <TextField
                label="New password"
                id="settings-new-password"
                type="password"
                autoComplete="new-password"
                required
                error={errors.newPassword?.message}
                {...register('newPassword', {
                  validate: (value, values) => {
                    if (!value) return 'Enter a new password.';
                    if (!isStrongPassword(value)) return PASSWORD_MESSAGE;
                    if (value === values.currentPassword) {
                      return 'Your new password must be different from your current password.';
                    }
                    return true;
                  },
                })}
              />

              <ul
                aria-label="New password requirements"
                className="grid grid-cols-1 gap-1.5 sm:grid-cols-2"
              >
                {checks.map((check) => (
                  <li
                    key={check.id}
                    className={`flex items-center gap-1.5 text-xs ${
                      check.met ? 'text-emerald-700' : 'text-slate-500'
                    }`}
                  >
                    <span
                      aria-hidden="true"
                      className={`flex h-4 w-4 items-center justify-center rounded-full border ${
                        check.met
                          ? 'border-emerald-200 bg-emerald-50 text-emerald-600'
                          : 'border-slate-200 bg-zeno-surface text-transparent'
                      }`}
                    >
                      <Check className="h-3 w-3" />
                    </span>
                    <span>
                      {check.label}
                      <span className="sr-only">{check.met ? ' — met' : ' — not met'}</span>
                    </span>
                  </li>
                ))}
              </ul>

              <TextField
                label="Confirm new password"
                id="settings-confirm-password"
                type="password"
                autoComplete="new-password"
                required
                error={errors.confirmPassword?.message}
                {...register('confirmPassword', {
                  validate: (value, values) => {
                    if (!value) return 'Confirm your new password.';
                    if (value !== values.newPassword) return 'Passwords do not match.';
                    return true;
                  },
                })}
              />

              <div className="flex justify-end border-t border-zeno-border pt-5">
                <Button type="submit" loading={isSubmitting} icon={ShieldCheck}>
                  {isSubmitting ? 'Updating password…' : 'Update password'}
                </Button>
              </div>
            </form>
          </Card>

          <Card className="border-blue-100 bg-blue-50/50 p-5">
            <h2 className="text-sm font-semibold text-blue-900">Account security</h2>
            <p className="mt-1.5 text-xs leading-5 text-blue-900/80">
              Sessions use a signed token that expires automatically. Signing out revokes the
              current token immediately, and changing your password invalidates all other
              sessions.
            </p>
          </Card>
        </div>
      </div>
    </div>
  );
}
