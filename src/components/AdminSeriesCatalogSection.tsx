import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  EyeOff,
  Film,
  FileCheck2,
  Loader2,
  Lock,
  RefreshCw,
  ShieldAlert,
  Unlock,
} from 'lucide-react';
import {
  loadAdminSeriesCatalog,
  resolveAdminCatalogEmptyState,
} from '../services/adminCatalogService';
import { VerifiedAdminProfile } from '../types/adminAuth';
import {
  AdminCatalogEpisodeRecord,
  AdminCatalogLoadOutcome,
  AdminCatalogSeriesRecord,
  AdminSeriesPublicationStatus,
} from '../types/adminCatalog';
import { Language } from '../types/drama';

interface AdminSeriesCatalogSectionProps {
  lang: Language;
  profile: VerifiedAdminProfile;
}

type AdminCatalogFilter = 'all' | 'production' | 'legacy';

const PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS = 9_999_999_999_999;

const PUBLICATION_STATUS_META: Record<
  AdminSeriesPublicationStatus,
  { ar: string; en: string; className: string }
> = {
  published: {
    ar: 'منشور',
    en: 'Published',
    className: 'bg-[#0D2818] text-[#86EFAC] border-[#1B4D30]',
  },
  draft: {
    ar: 'مسودة',
    en: 'Draft',
    className: 'bg-[#1D161A] text-[#D4C5C7] border-[#382A31]',
  },
  publishing: {
    ar: 'قيد النشر',
    en: 'Publishing',
    className: 'bg-[#2B1F0A] text-[#FCD34D] border-[#593E12]',
  },
  unpublishing: {
    ar: 'قيد سحب النشر',
    en: 'Unpublishing',
    className: 'bg-[#2A140B] text-[#FDBA74] border-[#5C2914]',
  },
  unknown: {
    ar: 'غير محدد',
    en: 'Unknown',
    className: 'bg-[#2B0C14] text-[#FCA5A5] border-[#5C1A2A]',
  },
};

function formatEpochMs(epochMs: number | null, isAr: boolean): string {
  if (epochMs === null) {
    return isAr ? 'دائم (بلا تاريخ انتهاء)' : 'Perpetual (No expiry)';
  }
  if (epochMs === PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS) {
    return isAr ? 'دائم (Perpetual)' : 'Perpetual';
  }
  if (!epochMs || epochMs <= 0) {
    return '—';
  }
  try {
    return new Intl.DateTimeFormat(isAr ? 'ar-KW' : 'en-US', {
      year: 'numeric',
      month: 'short',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).format(new Date(epochMs));
  } catch {
    return String(epochMs);
  }
}

function renderEpisodeLockBadge(ep: AdminCatalogEpisodeRecord, isAr: boolean) {
  if (ep.lockMetadataStatus === 'EXPLICIT_UNLOCKED') {
    return (
      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-[#0E261A] border border-[#1E4B33] text-[11px] font-semibold text-[#86EFAC]">
        <Unlock className="w-3 h-3" />
        <span>{isAr ? 'مجانية' : 'Free'}</span>
      </span>
    );
  }
  if (ep.lockMetadataStatus === 'EXPLICIT_LOCKED') {
    return (
      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-[#2A1D0B] border border-[#5B3D12] text-[11px] font-semibold text-[#FCD34D]">
        <Lock className="w-3 h-3" />
        <span>
          {isAr
            ? `مقفلة (${ep.unlockCostCoins} نقطة)`
            : `Locked (${ep.unlockCostCoins} pts)`}
        </span>
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-[#2E0B13] border border-[#6E1A2E] text-[11px] font-semibold text-[#FCA5A5]">
      <ShieldAlert className="w-3 h-3" />
      <span>{isAr ? 'بيانات قفل غير صالحة (Fail Closed)' : 'Invalid Lock Metadata (Fail Closed)'}</span>
    </span>
  );
}

export const AdminSeriesCatalogSection: React.FC<
  AdminSeriesCatalogSectionProps
> = ({ lang, profile }) => {
  const isAr = lang === 'ar';
  const [loading, setLoading] = useState(true);
  const [outcome, setOutcome] = useState<AdminCatalogLoadOutcome | null>(null);
  const [filter, setFilter] = useState<AdminCatalogFilter>('all');
  const [expandedSeriesIds, setExpandedSeriesIds] = useState<Record<string, boolean>>({});

  const fetchCatalog = useCallback(async () => {
    setLoading(true);
    const result = await loadAdminSeriesCatalog(profile);
    setOutcome(result);
    if (result.status === 'loaded') {
      const legacyExpanded: Record<string, boolean> = {};
      for (const s of result.series) {
        if (s.isLegacyDemo) {
          legacyExpanded[s.id] = true;
        }
      }
      setExpandedSeriesIds((prev) => ({ ...legacyExpanded, ...prev }));
    }
    setLoading(false);
  }, [profile]);

  useEffect(() => {
    void fetchCatalog();
  }, [fetchCatalog]);

  const toggleExpand = (seriesId: string) => {
    setExpandedSeriesIds((prev) => ({
      ...prev,
      [seriesId]: !prev[seriesId],
    }));
  };

  const filteredSeries: AdminCatalogSeriesRecord[] =
    outcome?.status === 'loaded'
      ? outcome.series.filter((item) => {
          if (filter === 'legacy') return item.isLegacyDemo;
          if (filter === 'production') return !item.isLegacyDemo;
          return true;
        })
      : [];

  return (
    <div className="rounded-3xl bg-[#11060B] border border-[#2F121D] p-6 sm:p-8 shadow-[0_24px_64px_rgba(0,0,0,0.6)] space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-[#251018] pb-5">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-2xl bg-[#240B14] border border-[#56192B] flex items-center justify-center text-[#F87171]">
            <Film className="w-5 h-5" />
          </div>
          <div>
            <h2 className="font-display text-lg sm:text-xl font-bold text-white">
              {isAr
                ? 'كتالوج المسلسلات الإداري (قراءة فقط)'
                : 'Admin Series Catalog (Read-Only)'}
            </h2>
            <p className="text-xs text-[#A9959A]">
              {isAr
                ? 'يعرض جميع المسلسلات في Firestore بما فيها سجلات Legacy / Demo المخفية عن الزوار، دون أي تعديل أو حذف.'
                : 'Displays all Firestore series including Legacy / Demo records hidden from public visitors, strictly read-only.'}
            </p>
          </div>
        </div>

        <button
          type="button"
          disabled={loading}
          onClick={() => void fetchCatalog()}
          className="px-3.5 py-2 rounded-xl bg-[#1D0D14] hover:bg-[#2C131E] disabled:opacity-60 border border-[#421A2A] text-xs font-semibold text-white inline-flex items-center gap-1.5 cursor-pointer self-start sm:self-auto"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
          <span>{isAr ? 'تحديث القائمة' : 'Refresh Catalog'}</span>
        </button>
      </div>

      {loading && (
        <div className="py-10 flex flex-col items-center justify-center text-center gap-3">
          <Loader2 className="w-7 h-7 text-[#E11D38] animate-spin" />
          <p className="text-sm text-[#D4C5C7]">
            {isAr
              ? 'جاري قراءة المسلسلات والحلقات من خادم Firestore...'
              : 'Loading series and episodes from Firestore server...'}
          </p>
        </div>
      )}

      {!loading && outcome && outcome.status !== 'loaded' && (
        <div
          role="alert"
          className="rounded-2xl bg-[#241309] border border-[#6E3A14] p-4 space-y-1.5"
        >
          <div className="flex items-center gap-2 text-sm font-bold text-[#FCD34D]">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>
              {isAr
                ? 'تعذّرت قراءة كتالوج الإدارة من Firestore'
                : 'Unable to load Admin Series Catalog from Firestore'}
            </span>
          </div>
          <p className="text-xs text-[#EADFD8] leading-relaxed">
            {outcome.errorDetail}
          </p>
          <p dir="ltr" className="text-[11px] font-mono text-[#D6B99E]">
            Code: {outcome.errorCode}
          </p>
        </div>
      )}

      {!loading && outcome?.status === 'loaded' && (
        <>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-3.5">
              <div className="text-[11px] text-[#8F7A7E]">
                {isAr ? 'إجمالي المسلسلات' : 'Total Series'}
              </div>
              <div className="text-xl font-bold text-white mt-0.5">
                {outcome.counts.totalSeries}
              </div>
            </div>
            <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-3.5">
              <div className="text-[11px] text-[#8F7A7E]">
                {isAr ? 'مسلسلات الإنتاج' : 'Production Series'}
              </div>
              <div className="text-xl font-bold text-white mt-0.5">
                {outcome.counts.productionSeries}
              </div>
            </div>
            <div className="rounded-2xl bg-[#0B0508] border border-[#4A2E0D] p-3.5">
              <div className="text-[11px] text-[#FCD34D]">
                {isAr ? 'سجلات Legacy / Demo' : 'Legacy / Demo Series'}
              </div>
              <div className="text-xl font-bold text-[#FDE68A] mt-0.5">
                {outcome.counts.legacySeries}
              </div>
            </div>
            <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-3.5">
              <div className="text-[11px] text-[#8F7A7E]">
                {isAr ? 'إجمالي الحلقات المقروءة' : 'Loaded Episodes'}
              </div>
              <div className="text-xl font-bold text-white mt-0.5">
                {outcome.counts.totalEpisodes}
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {(
              [
                {
                  key: 'all',
                  label: isAr
                    ? `الكل (${outcome.counts.totalSeries})`
                    : `All (${outcome.counts.totalSeries})`,
                },
                {
                  key: 'production',
                  label: isAr
                    ? `الإنتاج (${outcome.counts.productionSeries})`
                    : `Production (${outcome.counts.productionSeries})`,
                },
                {
                  key: 'legacy',
                  label: `Legacy / Demo (${outcome.counts.legacySeries})`,
                },
              ] as const
            ).map((tab) => {
              const active = filter === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setFilter(tab.key)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition-colors cursor-pointer ${
                    active
                      ? 'bg-[#2B0E18] border-[#7E213C] text-white'
                      : 'bg-[#0B0508] border-[#241017] text-[#B8A5A9] hover:text-white'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {(() => {
            const emptyStateKind = resolveAdminCatalogEmptyState(
              outcome.counts.totalSeries,
              filteredSeries.length
            );
            if (emptyStateKind === 'database_empty') {
              return (
                <div
                  data-testid="admin-catalog-empty-db"
                  className="rounded-2xl bg-[#0B0508] border border-[#1E3B2B] p-6 text-center space-y-2.5"
                >
                  <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#0D2818] border border-[#1B4D30] text-xs font-semibold text-[#86EFAC]">
                    <CheckCircle2 className="w-3.5 h-3.5 shrink-0" />
                    <span>
                      {isAr
                        ? 'الاتصال بـ Firestore سليم'
                        : 'Firestore Connected'}
                    </span>
                  </div>
                  <h3 className="text-sm sm:text-base font-bold text-white">
                    {isAr
                      ? 'لا توجد مسلسلات مضافة في قاعدة البيانات حالياً'
                      : 'No series are currently stored in the database'}
                  </h3>
                  <p className="text-xs sm:text-sm text-[#A9959A] max-w-lg mx-auto leading-relaxed">
                    {isAr
                      ? 'تم الاتصال بقاعدة بيانات Firestore بنجاح دون أي خطأ. الكتالوج الإداري في وضع القراءة فقط وجاهز لعرض أول عمل وحلقاته فور إضافته.'
                      : 'Firestore responded normally with zero errors. The read-only admin catalog is ready to display the first series and its episodes once added.'}
                  </p>
                </div>
              );
            }
            if (emptyStateKind === 'filter_empty') {
              return (
                <div
                  data-testid="admin-catalog-empty-filter"
                  className="rounded-2xl bg-[#0B0508] border border-[#241017] p-6 text-center space-y-3"
                >
                  <p className="text-sm text-[#C9B9BC]">
                    {isAr
                      ? 'لا توجد مسلسلات مطابقة للفلتر المحدد حالياً.'
                      : 'No series match the currently selected filter.'}
                  </p>
                  <button
                    type="button"
                    onClick={() => setFilter('all')}
                    className="px-3.5 py-1.5 rounded-xl bg-[#1D0D14] hover:bg-[#2C131E] border border-[#421A2A] text-xs font-semibold text-white cursor-pointer"
                  >
                    {isAr ? 'عرض جميع المسلسلات' : 'Show All Series'}
                  </button>
                </div>
              );
            }
            return null;
          })()}

          {filteredSeries.length > 0 && (
            <div className="space-y-4">
              {filteredSeries.map((series) => {
                const pubMeta = PUBLICATION_STATUS_META[series.publicationStatus];
                const isExpanded = Boolean(expandedSeriesIds[series.id]);

                return (
                  <article
                    key={series.id}
                    data-series-id={series.id}
                    data-legacy-demo={series.isLegacyDemo ? 'true' : 'false'}
                    className={`rounded-2xl bg-[#0B0508] border p-4 sm:p-5 space-y-4 ${
                      series.isLegacyDemo
                        ? 'border-[#6E4412]'
                        : 'border-[#241017]'
                    }`}
                  >
                    <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                      <div className="space-y-1.5 min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <h3 className="text-base font-bold text-white break-words">
                            {series.title}
                          </h3>

                          {series.isLegacyDemo && (
                            <span
                              data-testid="legacy-demo-badge"
                              className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-md bg-[#332008] border border-[#8A5615] text-[11px] font-bold text-[#FDE68A]"
                            >
                              Legacy / Demo
                            </span>
                          )}

                          <span
                            className={`inline-flex items-center px-2 py-0.5 rounded-md border text-[11px] font-semibold ${pubMeta.className}`}
                          >
                            {pubMeta[lang]}
                          </span>

                          {series.isLegacyDemo && (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-[#1B1117] border border-[#3B212D] text-[11px] text-[#D4C5C7]">
                              <EyeOff className="w-3 h-3" />
                              <span>
                                {isAr
                                  ? 'مخفي عن الكتالوج العام'
                                  : 'Hidden from Public Catalog'}
                              </span>
                            </span>
                          )}
                        </div>

                        <div
                          dir="ltr"
                          className="text-xs font-mono text-[#9E888C] flex flex-wrap gap-x-4 gap-y-1"
                        >
                          <span>seriesId: {series.id}</span>
                          <span>category: {series.category}</span>
                          <span>
                            episodes: {series.episodes.length} (total:{' '}
                            {series.totalEpisodesCount} / pub:{' '}
                            {series.publishedEpisodesCount} / aud:{' '}
                            {series.publishedToAudienceEpisodesCount})
                          </span>
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => toggleExpand(series.id)}
                        className="px-3 py-1.5 rounded-xl bg-[#190C12] hover:bg-[#26121C] border border-[#381827] text-xs font-semibold text-[#E5D4D7] inline-flex items-center gap-1.5 cursor-pointer shrink-0 self-start"
                      >
                        <span>
                          {isExpanded
                            ? isAr
                              ? 'إخفاء التفاصيل'
                              : 'Hide Details'
                            : isAr
                              ? 'عرض الحلقات والحقوق'
                              : 'Episodes & Rights'}
                        </span>
                        {isExpanded ? (
                          <ChevronUp className="w-3.5 h-3.5" />
                        ) : (
                          <ChevronDown className="w-3.5 h-3.5" />
                        )}
                      </button>
                    </div>

                    {series.description && (
                      <p className="text-xs sm:text-sm text-[#C9B9BC] leading-relaxed">
                        {series.description}
                      </p>
                    )}

                    {series.schemaWarnings.length > 0 && (
                      <div className="rounded-xl bg-[#1E1308] border border-[#54340F] px-3 py-2 text-[11px] text-[#FDE68A] space-y-0.5">
                        <div className="font-semibold">
                          {isAr
                            ? 'ملاحظة توافق مخطط (للعرض فقط — بدون تعديل تلقائي):'
                            : 'Schema Compatibility Notice (Read-Only — No Auto-Migration):'}
                        </div>
                        <div dir="ltr" className="font-mono break-all text-[#FCD34D]/90">
                          {series.schemaWarnings.join(' | ')}
                        </div>
                      </div>
                    )}

                    {isExpanded && (
                      <div className="pt-3 border-t border-[#221017] space-y-4">
                        {/* Episodes Subcollection */}
                        <div className="space-y-2.5">
                          <div className="flex items-center justify-between">
                            <h4 className="text-xs font-bold text-[#E5D4D7]">
                              {isAr
                                ? `الحلقات (${series.episodes.length})`
                                : `Episodes (${series.episodes.length})`}
                            </h4>
                            <span className="text-[11px] text-[#8F7A7E]">
                              {isAr
                                ? `آخر تحديث: ${formatEpochMs(series.updatedAtEpochMs, isAr)}`
                                : `Updated: ${formatEpochMs(series.updatedAtEpochMs, isAr)}`}
                            </span>
                          </div>

                          {series.episodesLoadError ? (
                            <div className="rounded-xl bg-[#2A0B14] border border-[#68192C] p-3 text-xs text-[#FCA5A5]">
                              {series.episodesLoadError}
                            </div>
                          ) : series.episodes.length === 0 ? (
                            <div className="rounded-xl bg-[#11080C] border border-[#221017] p-3 text-xs text-[#8F7A7E]">
                              {isAr
                                ? 'لا توجد حلقات مسجلة تحت هذا المسلسل.'
                                : 'No episodes found under this series.'}
                            </div>
                          ) : (
                            <div className="space-y-2">
                              {series.episodes.map((ep) => (
                                <div
                                  key={ep.id}
                                  data-episode-id={ep.id}
                                  className="rounded-xl bg-[#12080D] border border-[#25111A] p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5"
                                >
                                  <div className="space-y-1 min-w-0">
                                    <div className="flex flex-wrap items-center gap-2">
                                      <span className="text-xs font-bold text-white">
                                        #{ep.episodeNumber} — {ep.title}
                                      </span>
                                      {ep.isLegacyDemo && (
                                        <span className="px-2 py-0.5 rounded bg-[#332008] border border-[#8A5615] text-[10px] font-bold text-[#FDE68A]">
                                          Legacy / Demo
                                        </span>
                                      )}
                                      {renderEpisodeLockBadge(ep, isAr)}
                                    </div>
                                    <div
                                      dir="ltr"
                                      className="text-[11px] font-mono text-[#9E888C] flex flex-wrap gap-x-3 gap-y-0.5"
                                    >
                                      <span>id: {ep.id}</span>
                                      <span>duration: {ep.durationLabel}</span>
                                      <span>
                                        isPublished: {String(ep.isPublished)}
                                      </span>
                                      <span>
                                        seriesIsPublished:{' '}
                                        {String(ep.seriesIsPublished)}
                                      </span>
                                    </div>
                                  </div>
                                </div>
                              ))}
                            </div>
                          )}
                        </div>

                        {/* Preserved Rights Document (Primary Owner Only) */}
                        <div className="rounded-xl bg-[#12080D] border border-[#28131D] p-3.5 space-y-2">
                          <div className="flex items-center gap-2 text-xs font-bold text-[#E5D4D7]">
                            <FileCheck2 className="w-4 h-4 text-[#F87171]" />
                            <span>
                              {isAr
                                ? `وثيقة الحقوق (series_rights/${series.id})`
                                : `Series Rights (series_rights/${series.id})`}
                            </span>
                          </div>

                          {series.rights.status ===
                            'restricted_non_primary_owner' && (
                            <p className="text-xs text-[#9E888C]">
                              {isAr
                                ? 'عرض وثيقة الحقوق محصور بالمالك الأساسي (Primary Owner) فقط وفق قواعد Firestore.'
                                : 'Series rights documents are restricted to the Primary Owner per Firestore rules.'}
                            </p>
                          )}

                          {series.rights.status === 'missing' && (
                            <p className="text-xs text-[#9E888C]">
                              {isAr
                                ? 'لا توجد وثيقة مسجلة في series_rights لهذا المسلسل (تم الحفاظ على الحالة كما هي دون إنشاء).'
                                : 'No series_rights document exists for this series (preserved as-is with zero writes).'}
                            </p>
                          )}

                          {series.rights.status === 'error' && (
                            <p className="text-xs text-[#FCA5A5]">
                              {isAr
                                ? `تعذّرت قراءة وثيقة الحقوق (${series.rights.errorCode}): ${series.rights.message}`
                                : `Unable to read series_rights (${series.rights.errorCode}): ${series.rights.message}`}
                            </p>
                          )}

                          {series.rights.status === 'loaded' && (
                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'صاحب الحقوق: ' : 'Rights Holder: '}
                                </span>
                                <span className="text-white font-semibold">
                                  {series.rights.record.rightsHolder || '—'}
                                </span>
                              </div>
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'نوع الترخيص: ' : 'License Type: '}
                                </span>
                                <span dir="ltr" className="text-white font-mono">
                                  {series.rights.record.licenseType || '—'}
                                </span>
                              </div>
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'مرجع العقد: ' : 'Contract Ref: '}
                                </span>
                                <span dir="ltr" className="text-[#E5D4D7] font-mono">
                                  {series.rights.record.contractReferenceNumber || '—'}
                                </span>
                              </div>
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'النطاق الجغرافي: ' : 'Regions: '}
                                </span>
                                <span className="text-[#E5D4D7]">
                                  {series.rights.record.authorizedRegions || '—'}
                                </span>
                              </div>
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'انتهاء الترخيص: ' : 'License Expiry: '}
                                </span>
                                <span className="text-[#E5D4D7]">
                                  {formatEpochMs(
                                    series.rights.record.licenseExpiresAtEpochMs,
                                    isAr
                                  )}
                                </span>
                              </div>
                              <div>
                                <span className="text-[#8F7A7E]">
                                  {isAr ? 'آخر تحقق بواسطة: ' : 'Verified By UID: '}
                                </span>
                                <span dir="ltr" className="text-[#C9B9BC] font-mono">
                                  {series.rights.record.verifiedByUid || '—'}
                                </span>
                              </div>
                            </div>
                          )}
                        </div>
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
          )}
        </>
      )}
    </div>
  );
};
