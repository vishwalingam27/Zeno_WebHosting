import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate } from 'react-router-dom';
import { Check } from 'lucide-react';
import { Alert } from '../components/ui/Alert';
import { Button } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { TextField } from '../components/ui/TextField';
import { useAuth } from '../hooks/useAuth';
import { getApiError } from '../services/api';
import { ROUTES } from '../utils/constants';
import {
  evaluatePassword,
  validateEmail,
  validateFullName,
  validatePassword,
  validateUsername,
} from '../utils/validators';

const FIELD_NAMES = ['fullName', 'username', 'email', 'password'];

/**
 * Account creation page with a live password-strength checklist that mirrors
 * the backend password policy.
 */
export default function RegisterPage() {
  const { register: registerAccount } = useAuth();
  const navigate = useNavigate();
  const [formError, setFormError] = useState(null);

  const {
    register,
    handleSubmit,
    control,
    setError,
    formState: { errors, isSubmitting },
  } = useForm({
    defaultValues: { fullName: '', username: '', email: '', password: '', confirmPassword: '' },
  });

  const passwordValue = useWatch({ control, name: 'password' });
  const passwordChecks = evaluatePassword(passwordValue);

  const onSubmit = async (values) => {
    setFormError(null);
    try {
      await registerAccount({
        fullName: values.fullName.trim(),
        username: values.username.trim().toLowerCase(),
        email: values.email.trim().toLowerCase(),
        password: values.password,
      });
      navigate(ROUTES.dashboard, { replace: true });
    } catch (error) {
      const apiError = getApiError(error);
      if (apiError.fieldErrors) {
        Object.entries(apiError.fieldErrors).forEach(([field, message]) => {
          if (FIELD_NAMES.includes(field)) {
            setError(field, { type: 'server', message });
          }
        });
      }
      if (apiError.status === 429 && apiError.retryAfter != null) {
        setFormError({
          ...apiError,
          message: `${apiError.message} Try again in ${apiError.retryAfter} seconds.`,
        });
      } else {
        setFormError(apiError);
      }
    }
  };

  return (
    <Card className="p-6 sm:p-8">
      <div>
        <h1 className="text-xl font-semibold tracking-tight text-zeno-ink">Create your account</h1>
        <p className="mt-1 text-sm text-zeno-muted">
          Start publishing static websites in a few minutes.
        </p>
      </div>

      {formError ? (
        <Alert variant="error" className="mt-5">
          {formError.message}
        </Alert>
      ) : null}

      <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-6 space-y-4">
        <TextField
          label="Full name"
          id="register-fullname"
          type="text"
          autoComplete="name"
          placeholder="Ada Lovelace"
          required
          error={errors.fullName?.message}
          {...register('fullName', { validate: validateFullName })}
        />
        <TextField
          label="Username"
          id="register-username"
          type="text"
          autoComplete="username"
          placeholder="ada_lovelace"
          hint="3–30 characters. Letters, numbers and underscores; must start with a letter. Used in your hosted URLs."
          required
          error={errors.username?.message}
          {...register('username', { validate: validateUsername })}
        />
        <TextField
          label="Email"
          id="register-email"
          type="email"
          autoComplete="email"
          placeholder="you@example.com"
          required
          error={errors.email?.message}
          {...register('email', { validate: validateEmail })}
        />
        <TextField
          label="Password"
          id="register-password"
          type="password"
          autoComplete="new-password"
          placeholder="Create a strong password"
          required
          error={errors.password?.message}
          {...register('password', { validate: validatePassword })}
        />

        <ul aria-label="Password requirements" className="grid grid-cols-1 gap-1.5 sm:grid-cols-2">
          {passwordChecks.map((check) => (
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
          label="Confirm password"
          id="register-confirm"
          type="password"
          autoComplete="new-password"
          placeholder="Re-enter your password"
          required
          error={errors.confirmPassword?.message}
          {...register('confirmPassword', {
            validate: (value, values) => {
              if (!value) return 'Confirm your password.';
              if (value !== values.password) return 'Passwords do not match.';
              return true;
            },
          })}
        />

        <Button type="submit" fullWidth size="lg" loading={isSubmitting}>
          {isSubmitting ? 'Creating account…' : 'Create account'}
        </Button>
      </form>

      <p className="mt-6 text-center text-sm text-zeno-muted">
        Already have an account?{' '}
        <Link
          to={ROUTES.login}
          className="font-medium text-blue-700 hover:text-blue-800 hover:underline"
        >
          Sign in
        </Link>
      </p>
    </Card>
  );
}
