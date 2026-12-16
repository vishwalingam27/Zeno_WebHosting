import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Alert } from '../components/ui/Alert';
import { Button } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { TextField } from '../components/ui/TextField';
import { useAuth } from '../hooks/useAuth';
import { getApiError } from '../services/api';
import { ROUTES } from '../utils/constants';

const NOTICES = {
  expired: {
    variant: 'warning',
    title: 'Your session has expired',
    message: 'Please sign in again to continue where you left off.',
  },
  'password-changed': {
    variant: 'success',
    title: 'Password updated',
    message: 'Your previous sessions were signed out. Sign in with your new password.',
  },
};

/**
 * Sign-in page. Accepts either the username or the email address.
 */
export default function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [formError, setFormError] = useState(null);
  const notice = NOTICES[location.state?.reason];

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm({ defaultValues: { identifier: '', password: '' } });

  const onSubmit = async (values) => {
    setFormError(null);
    try {
      await login(values.identifier.trim(), values.password);
      const from = location.state?.from;
      const target = from?.pathname
        ? `${from.pathname}${from.search || ''}${from.hash || ''}`
        : ROUTES.dashboard;
      navigate(target, { replace: true });
    } catch (error) {
      const apiError = getApiError(error);
      if (apiError.fieldErrors) {
        Object.entries(apiError.fieldErrors).forEach(([field, message]) => {
          if (field === 'identifier' || field === 'password') {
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
        <h1 className="text-xl font-semibold tracking-tight text-zeno-ink">Welcome back</h1>
        <p className="mt-1 text-sm text-zeno-muted">
          Sign in to manage your websites and deployments.
        </p>
      </div>

      {notice ? (
        <Alert variant={notice.variant} title={notice.title} className="mt-5">
          {notice.message}
        </Alert>
      ) : null}

      {formError ? (
        <Alert variant="error" className="mt-5">
          {formError.message}
        </Alert>
      ) : null}

      <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-6 space-y-4">
        <TextField
          label="Email or username"
          id="login-identifier"
          type="text"
          autoComplete="username"
          placeholder="you@example.com"
          required
          error={errors.identifier?.message}
          {...register('identifier', {
            validate: (value) => (value.trim() ? true : 'Enter your email or username.'),
          })}
        />
        <TextField
          label="Password"
          id="login-password"
          type="password"
          autoComplete="current-password"
          placeholder="Enter your password"
          required
          error={errors.password?.message}
          {...register('password', {
            validate: (value) => (value ? true : 'Password is required.'),
          })}
        />
        <Button type="submit" fullWidth size="lg" loading={isSubmitting}>
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </Button>
      </form>

      <p className="mt-6 text-center text-sm text-zeno-muted">
        New to Project Zeno?{' '}
        <Link
          to={ROUTES.register}
          className="font-medium text-blue-700 hover:text-blue-800 hover:underline"
        >
          Create an account
        </Link>
      </p>
    </Card>
  );
}
