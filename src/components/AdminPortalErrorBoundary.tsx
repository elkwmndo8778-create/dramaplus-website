import React from 'react';
import { AlertTriangle, ArrowLeft, ArrowRight, RefreshCw } from 'lucide-react';
import { Language } from '../types/drama';

interface AdminPortalErrorBoundaryProps {
  lang: Language;
  onBackToSite: () => void;
  children: React.ReactNode;
}

interface AdminPortalErrorBoundaryState {
  hasError: boolean;
  errorMessage: string | null;
}

/**
 * Fail-Closed React ErrorBoundary for the lazy-loaded Admin Portal.
 * Prevents blank screens on chunk load failures or unexpected runtime exceptions
 * while strictly keeping protected admin surfaces closed.
 */
export class AdminPortalErrorBoundary extends React.Component<
  AdminPortalErrorBoundaryProps,
  AdminPortalErrorBoundaryState
> {
  constructor(props: AdminPortalErrorBoundaryProps) {
    super(props);
    this.state = { hasError: false, errorMessage: null };
  }

  static getDerivedStateFromError(error: unknown): AdminPortalErrorBoundaryState {
    const message =
      error instanceof Error && error.message
        ? error.message
        : 'Unexpected error while loading the Admin Portal.';
    return {
      hasError: true,
      errorMessage: message,
    };
  }

  override componentDidCatch(error: unknown): void {
    console.error('[AdminPortalErrorBoundary] Failed to render Admin Portal:', error);
  }

  private handleRetry = (): void => {
    this.setState({ hasError: false, errorMessage: null });
  };

  override render(): React.ReactNode {
    if (!this.state.hasError) {
      return this.props.children;
    }

    const isAr = this.props.lang === 'ar';
    const BackIcon = isAr ? ArrowRight : ArrowLeft;

    return (
      <section
        dir={isAr ? 'rtl' : 'ltr'}
        className="max-w-[540px] mx-auto px-4 py-12 sm:py-16"
      >
        <div
          role="alert"
          className="rounded-3xl bg-[#11060B] border border-[#6E3A14] shadow-[0_24px_64px_rgba(0,0,0,0.65)] p-6 sm:p-8 space-y-5"
        >
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-[#241309] border border-[#6E3A14] flex items-center justify-center text-[#FCD34D] shrink-0">
              <AlertTriangle className="w-5 h-5" />
            </div>
            <div>
              <h1 className="font-display text-lg font-bold text-white">
                {isAr
                  ? 'تعذّر تحميل بوابة الإدارة (Fail Closed)'
                  : 'Admin Portal Failed to Load (Fail Closed)'}
              </h1>
              <p className="text-xs text-[#D6B99E]">
                {isAr
                  ? 'تم إبقاء لوحة الإدارة مغلقة تلقائياً لحدوث خطأ أثناء التحميل.'
                  : 'Admin access remains closed due to a loading error.'}
              </p>
            </div>
          </div>

          {this.state.errorMessage && (
            <p
              dir="ltr"
              className="rounded-xl bg-[#0A0507] border border-[#341622] px-3 py-2 text-xs font-mono text-[#E5D4D7] break-words"
            >
              {this.state.errorMessage}
            </p>
          )}

          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={this.handleRetry}
              className="flex-1 py-2.5 px-4 rounded-xl bg-[#240B14] hover:bg-[#35101D] border border-[#56192A] text-white text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer"
            >
              <RefreshCw className="w-4 h-4" />
              <span>{isAr ? 'إعادة المحاولة' : 'Retry'}</span>
            </button>

            <button
              type="button"
              onClick={this.props.onBackToSite}
              className="py-2.5 px-4 rounded-xl bg-[#181014] hover:bg-[#24161D] border border-[#351F2A] text-[#D4C5C7] hover:text-white text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer"
            >
              <BackIcon className="w-4 h-4" />
              <span>{isAr ? 'العودة للموقع' : 'Back to Site'}</span>
            </button>
          </div>
        </div>
      </section>
    );
  }
}
