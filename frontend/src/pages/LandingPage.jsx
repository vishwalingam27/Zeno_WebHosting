import {
  ArrowRight,
  CheckCircle2,
  Clock3,
  FileCheck2,
  Globe,
  History,
  Lock,
  ShieldCheck,
  UploadCloud,
  Zap,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { ButtonLink } from '../components/ui/Button';
import { useAuth } from '../hooks/useAuth';
import { LIMITS, ROUTES, STATUS_META, DEPLOYMENT_STATUS } from '../utils/constants';

const FEATURES = [
  {
    icon: ShieldCheck,
    title: 'Strict archive validation',
    description:
      'Every upload is inspected before extraction. Path traversal, symlinks, executables, oversized archives and nested archives are rejected with a clear reason.',
  },
  {
    icon: FileCheck2,
    title: 'Immutable releases',
    description:
      'Each deployment is stored as its own versioned release. A failed re-deploy never takes your currently published website offline.',
  },
  {
    icon: Globe,
    title: 'Clean hosted URL',
    description:
      'Published websites are served from a dedicated path with safe content types and sending-locked security headers.',
  },
  {
    icon: History,
    title: 'Deployment history',
    description:
      'See every version, its file count, extracted size and timestamp, and know at a glance which release is live.',
  },
  {
    icon: Clock3,
    title: 'Live status tracking',
    description:
      'Follow each deployment through validating, extracting and deploying until it is published — or read exactly why it failed.',
  },
  {
    icon: Lock,
    title: 'Account isolation',
    description:
      'Websites, deployments and settings are scoped to your account and protected with short-lived, revocable sessions.',
  },
];

const STEPS = [
  {
    icon: UploadCloud,
    title: 'Package your site',
    description: 'Put your static files in a ZIP archive with index.html at the top level.',
  },
  {
    icon: ShieldCheck,
    title: 'Upload and validate',
    description: 'Zeno streams the archive to an isolated staging area and checks every entry.',
  },
  {
    icon: Zap,
    title: 'Go live',
    description: 'Verified files are published as a new release and served immediately.',
  },
];

const PREVIEW_STEPS = [
  { status: DEPLOYMENT_STATUS.UPLOADING, done: true },
  { status: DEPLOYMENT_STATUS.VALIDATING, done: true },
  { status: DEPLOYMENT_STATUS.EXTRACTING, done: true },
  { status: DEPLOYMENT_STATUS.DEPLOYING, done: true },
  { status: DEPLOYMENT_STATUS.PUBLISHED, active: true },
];

/**
 * Marketing landing page. Public hero, feature grid, how-it-works steps and a
 * call to action — session-aware so returning users can jump to the dashboard.
 */
export default function LandingPage() {
  const { isAuthenticated } = useAuth();
  const primaryTarget = isAuthenticated ? ROUTES.dashboard : ROUTES.register;
  const primaryLabel = isAuthenticated ? 'Open your dashboard' : 'Start publishing';

  return (
    <div>
      {/* Hero */}
      <section className="relative overflow-hidden">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[32rem] bg-[radial-gradient(60%_60%_at_50%_0%,rgba(250,204,21,0.14),transparent_70%)]"
        />
        <div className="mx-auto grid w-full max-w-6xl items-center gap-12 px-4 py-16 sm:px-6 sm:py-20 lg:grid-cols-[minmax(0,1.05fr)_minmax(0,0.95fr)] lg:px-8 lg:py-28">
          <div>
            <span className="inline-flex items-center gap-2 rounded-full border border-blue-100 bg-blue-50 px-3 py-1 text-xs font-medium text-blue-700">
              <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-blue-500" />
              Static website hosting for developers
            </span>
            <h1 className="mt-5 text-4xl font-semibold tracking-tight text-zeno-ink sm:text-5xl">
              Ship static sites with a{' '}
              <span className="text-blue-600">single ZIP upload.</span>
            </h1>
            <p className="mt-5 max-w-xl text-base leading-7 text-zeno-muted">
              Project Zeno validates your archive, publishes it as an immutable release and
              serves it from a secure hosted URL — with live deployment status and a clear
              reason whenever something is rejected.
            </p>
            <div className="mt-8 flex flex-col gap-3 sm:flex-row">
              <ButtonLink to={primaryTarget} size="lg" iconRight={ArrowRight}>
                {primaryLabel}
              </ButtonLink>
              {isAuthenticated ? (
                <ButtonLink to={ROUTES.upload} size="lg" variant="secondary" icon={UploadCloud}>
                  Upload a website
                </ButtonLink>
              ) : (
                <ButtonLink to={ROUTES.login} size="lg" variant="secondary">
                  Sign in to your account
                </ButtonLink>
              )}
            </div>
            <ul className="mt-8 flex flex-wrap gap-x-6 gap-y-2 text-sm text-slate-600">
              <li className="flex items-center gap-1.5">
                <CheckCircle2 aria-hidden="true" className="h-4 w-4 text-emerald-600" />
                ZIP up to {LIMITS.maxUploadLabel}
              </li>
              <li className="flex items-center gap-1.5">
                <CheckCircle2 aria-hidden="true" className="h-4 w-4 text-emerald-600" />
                Up to {LIMITS.maxFileCount} files
              </li>
              <li className="flex items-center gap-1.5">
                <CheckCircle2 aria-hidden="true" className="h-4 w-4 text-emerald-600" />
                {LIMITS.maxExtractedLabel} extracted
              </li>
            </ul>
          </div>

          {/* Product preview */}
          <div className="relative" aria-hidden="true">
            <div className="rounded-2xl border border-zeno-border bg-zeno-surface p-5 shadow-xl shadow-slate-900/[0.06]">
              <div className="flex items-center justify-between border-b border-zeno-border pb-4">
                <div>
                  <p className="text-xs font-medium uppercase tracking-wider text-slate-400">
                    Deployment
                  </p>
                  <p className="mt-0.5 text-sm font-semibold text-zeno-ink">portfolio-site</p>
                </div>
                <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-100 bg-emerald-50 px-2.5 py-0.5 text-xs font-medium text-emerald-700">
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  Published
                </span>
              </div>
              <ol className="mt-4 space-y-3">
                {PREVIEW_STEPS.map((step) => {
                  const meta = STATUS_META[step.status];
                  return (
                    <li key={step.status} className="flex items-center gap-3">
                      <span
                        className={`flex h-6 w-6 items-center justify-center rounded-full border ${
                          step.active
                            ? 'border-emerald-200 bg-emerald-50 text-emerald-600'
                            : 'border-blue-100 bg-blue-50 text-blue-600'
                        }`}
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                      </span>
                      <div className="flex-1">
                        <p className="text-sm font-medium text-zeno-ink">{meta.label}</p>
                      </div>
                      <span className="text-xs text-slate-400">
                        {step.active ? 'Live' : 'Done'}
                      </span>
                    </li>
                  );
                })}
              </ol>
              <div className="mt-5 rounded-xl border border-zeno-border bg-slate-50 px-4 py-3">
                <p className="text-[11px] font-medium uppercase tracking-wider text-slate-400">
                  Hosted at
                </p>
                <p className="mt-0.5 truncate font-mono text-xs text-slate-600">
                  /sites/yourname/portfolio-site/
                </p>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Features */}
      <section id="features" className="border-t border-zeno-border bg-zeno-surface py-16 sm:py-20">
        <div className="mx-auto w-full max-w-6xl px-4 sm:px-6 lg:px-8">
          <div className="max-w-2xl">
            <p className="text-xs font-semibold uppercase tracking-wider text-blue-600">
              Built for safe publishing
            </p>
            <h2 className="mt-2 text-2xl font-semibold tracking-tight text-zeno-ink sm:text-3xl">
              A small platform that takes uploads seriously
            </h2>
            <p className="mt-3 text-sm leading-6 text-zeno-muted">
              Zeno handles the risky parts of accepting archives and serving user content so you
              can focus on building your site.
            </p>
          </div>
          <div className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {FEATURES.map((feature) => (
              <div
                key={feature.title}
                className="rounded-xl border border-zeno-border bg-zeno-surface p-5 shadow-sm shadow-slate-900/[0.03]"
              >
                <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
                  <feature.icon aria-hidden="true" className="h-4 w-4" />
                </span>
                <h3 className="mt-4 text-sm font-semibold text-zeno-ink">{feature.title}</h3>
                <p className="mt-1.5 text-sm leading-6 text-zeno-muted">{feature.description}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* How it works */}
      <section id="how-it-works" className="border-t border-zeno-border py-16 sm:py-20">
        <div className="mx-auto w-full max-w-6xl px-4 sm:px-6 lg:px-8">
          <div className="max-w-2xl">
            <p className="text-xs font-semibold uppercase tracking-wider text-blue-600">
              How it works
            </p>
            <h2 className="mt-2 text-2xl font-semibold tracking-tight text-zeno-ink sm:text-3xl">
              From archive to live site in three steps
            </h2>
          </div>
          <div className="mt-10 grid gap-5 md:grid-cols-3">
            {STEPS.map((step, index) => (
              <div key={step.title} className="relative rounded-xl border border-zeno-border bg-zeno-surface p-6">
                <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-zeno-accent text-black">
                  <step.icon aria-hidden="true" className="h-4 w-4" />
                </span>
                <p className="mt-4 text-xs font-semibold uppercase tracking-wider text-slate-400">
                  Step {index + 1}
                </p>
                <h3 className="mt-1 text-base font-semibold text-zeno-ink">{step.title}</h3>
                <p className="mt-1.5 text-sm leading-6 text-zeno-muted">{step.description}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* CTA */}
      <section className="border-t border-zeno-border bg-zeno-surface py-16">
        <div className="mx-auto w-full max-w-6xl px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col items-start justify-between gap-6 rounded-2xl bg-zeno-accent px-6 py-10 text-black sm:px-10 lg:flex-row lg:items-center">
            <div>
              <h2 className="text-2xl font-semibold tracking-tight text-black">
                Ready to publish your first site?
              </h2>
              <p className="mt-2 max-w-xl text-sm leading-6 text-black/80">
                Create an account, upload a ZIP archive and share your hosted link in minutes.
              </p>
            </div>
            <div className="flex shrink-0 flex-col gap-3 sm:flex-row">
              <Link
                to={primaryTarget}
                className="inline-flex h-11 items-center justify-center gap-2 rounded-lg bg-black px-5 text-sm font-medium text-zeno-accent transition-colors hover:bg-neutral-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-black/50"
              >
                {primaryLabel}
                <ArrowRight aria-hidden="true" className="h-4 w-4 shrink-0" />
              </Link>
              <Link
                to={isAuthenticated ? ROUTES.websites : ROUTES.login}
                className="inline-flex h-11 items-center justify-center rounded-lg border border-black/30 px-5 text-sm font-medium text-black transition-colors hover:bg-black/10 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-black/50"
              >
                {isAuthenticated ? 'View your websites' : 'I already have an account'}
              </Link>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
