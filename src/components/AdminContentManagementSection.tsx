import React, { useState } from 'react';
import { CheckCircle2, Loader2, PlusCircle, Save, ShieldAlert } from 'lucide-react';
import {
  AdminEpisodeInput,
  AdminSeriesDraftInput,
  AdminSeriesRightsInput,
  createAdminSeriesDraft,
  saveAdminEpisode,
  saveAdminSeriesRights,
  updateAdminSeriesDraft,
  publishAdminSeries,
  unpublishAdminSeries,
} from '../services/adminContentWriteService';
import { VerifiedAdminProfile } from '../types/adminAuth';
import { Language } from '../types/drama';
import { loadAdminSeriesCatalog } from '../services/adminCatalogService';
import { AdminCatalogSeriesRecord } from '../types/adminCatalog';

type Props = { lang: Language; profile: VerifiedAdminProfile };

const fieldClass = 'w-full rounded-xl border border-[#43202C] bg-[#0B0508] px-3 py-2.5 text-sm text-white placeholder:text-[#806D72] outline-none focus:border-[#C2415B]';
const labelClass = 'block text-xs font-semibold text-[#CDBCC0] mb-1.5';

// Keep audience publication closed until deployed Firebase rules are independently verified.
const PUBLICATION_CONTROLS_ENABLED = false;

export const AdminContentManagementSection: React.FC<Props> = ({ lang, profile }) => {
  const ar = lang === 'ar';
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [catalogSeries, setCatalogSeries] = useState<AdminCatalogSeriesRecord[]>([]);
  const [catalogLoading, setCatalogLoading] = useState(false);
  const [selectedSeriesId, setSelectedSeriesId] = useState('');
  const [selectedEpisodeId, setSelectedEpisodeId] = useState('');
  const [rightsRequiredFieldsMissing, setRightsRequiredFieldsMissing] = useState(false);
  const [seriesMode, setSeriesMode] = useState<'create' | 'update'>('create');
  const [series, setSeries] = useState<AdminSeriesDraftInput>({
    seriesId: '', title: '', description: '', category: 'drama', isFeatured: false, isExclusive: false,
  });
  const [episodeMode, setEpisodeMode] = useState<'create' | 'update'>('create');
  const [episodeSeriesId, setEpisodeSeriesId] = useState('');
  const [episode, setEpisode] = useState<AdminEpisodeInput>({
    episodeId: '', episodeNumber: 1, title: '', synopsis: '', durationLabel: '1:00',
    durationSeconds: 60, videoUrl: '', isPublished: false, isLockedByDefault: false, unlockCostCoins: 0,
  });
  const [rightsSeriesId, setRightsSeriesId] = useState('');
  const [lifecycleSeriesId, setLifecycleSeriesId] = useState('');
  const [rights, setRights] = useState<AdminSeriesRightsInput>({
    rightsHolder: '', licenseType: 'original', contractReferenceNumber: '',
    contractSummaryAndTerms: '', authorizedRegions: 'MENA', licenseValidFromEpochMs: Date.now(),
  });

  async function run(action: () => Promise<void>, success: string) {
    setBusy(true); setMessage(''); setError('');
    try { await action(); setMessage(success); }
    catch (e) { setError(e instanceof Error ? e.message : 'UNKNOWN_ERROR'); }
    finally { setBusy(false); }
  }

  async function loadExistingRecords() {
    setCatalogLoading(true); setError(''); setMessage('');
    try {
      const result = await loadAdminSeriesCatalog(profile);
      if (result.status !== 'loaded') throw new Error(result.errorCode);
      setCatalogSeries(result.series);
      if (result.series.length === 0) setMessage(ar ? 'لا توجد سجلات محفوظة للتحميل.' : 'No saved records were found.');
      else setMessage(ar ? `تم تحميل ${result.series.length} مسلسل من الخادم.` : `Loaded ${result.series.length} series from Firestore.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'CATALOG_LOAD_FAILED');
    } finally { setCatalogLoading(false); }
  }

  function selectExistingSeries(seriesId: string) {
    setSelectedSeriesId(seriesId);
    setSelectedEpisodeId('');
    const record = catalogSeries.find(item => item.id === seriesId);
    if (!record) return;
    setSeriesMode('update');
    setSeries({
      seriesId: record.id, title: record.title, description: record.description,
      category: record.category as AdminSeriesDraftInput['category'],
      isFeatured: record.isFeatured, isExclusive: record.isExclusive,
      tagline: record.tagline || undefined, secondaryCategory: (record.secondaryCategory ?? undefined) as AdminSeriesDraftInput['secondaryCategory'],
      coverKey: record.coverKey ?? undefined, coverImageUrl: record.coverImageUrl || undefined,
      rating: record.rating ?? undefined, releaseYear: record.releaseYear ?? undefined,
      cast: record.cast, director: record.director || undefined, ageRating: record.ageRating || undefined,
    });
    setEpisodeSeriesId(record.id);
    setRightsSeriesId(record.id);
    setLifecycleSeriesId(record.id);
    setRightsRequiredFieldsMissing(false);
    if (profile.isPrimaryOwner && record.rights.status === 'loaded') {
      const r = record.rights.record;
      setRightsRequiredFieldsMissing(!r.rightsHolder || !r.licenseType || !r.contractReferenceNumber || !r.contractSummaryAndTerms || !r.authorizedRegions || r.licenseValidFromEpochMs === null);
      setRights({
        rightsHolder: r.rightsHolder ?? '', licenseType: (['original','exclusive_license','non_exclusive_license','creative_commons','public_domain'].includes(r.licenseType ?? '') ? r.licenseType : 'original') as AdminSeriesRightsInput['licenseType'],
        contractReferenceNumber: r.contractReferenceNumber ?? '',
        contractSummaryAndTerms: r.contractSummaryAndTerms ?? '',
        authorizedRegions: r.authorizedRegions ?? '',
        licenseValidFromEpochMs: r.licenseValidFromEpochMs ?? 0,
        licenseExpiresAtEpochMs: r.licenseExpiresAtEpochMs,
        contractDocumentSha256: r.contractDocumentSha256 ?? undefined,
        licensorContactEmail: r.licensorContactEmail ?? undefined,
        internalNotes: r.internalNotes ?? undefined,
      });
    }
  }

  function selectExistingEpisode(episodeId: string) {
    setSelectedEpisodeId(episodeId);
    const parent = catalogSeries.find(item => item.id === selectedSeriesId);
    const record = parent?.episodes.find(item => item.id === episodeId);
    if (!record || !parent) return;
    setEpisodeMode('update');
    setEpisodeSeriesId(parent.id);
    setEpisode({
      episodeId: record.id, episodeNumber: record.episodeNumber, title: record.title,
      synopsis: record.synopsis, durationLabel: record.durationLabel,
      durationSeconds: record.durationSeconds, videoUrl: record.videoUrl,
      isPublished: record.isPublished, isLockedByDefault: record.isLockedByDefault,
      unlockCostCoins: record.unlockCostCoins,
    });
  }

  const updateSeriesField = <K extends keyof AdminSeriesDraftInput,>(key: K, value: AdminSeriesDraftInput[K]) =>
    setSeries(prev => ({ ...prev, [key]: value }));
  const updateEpisodeField = <K extends keyof AdminEpisodeInput,>(key: K, value: AdminEpisodeInput[K]) =>
    setEpisode(prev => ({ ...prev, [key]: value }));

  return (
    <section dir={ar ? 'rtl' : 'ltr'} className="mt-6 rounded-3xl border border-[#3A1724] bg-[#10070C] p-4 sm:p-6 space-y-5" data-testid="admin-content-management">
      <div className="flex items-start gap-3">
        <div className="rounded-xl border border-[#6B2338] bg-[#2A0B17] p-2 text-[#FB7185]"><PlusCircle className="h-5 w-5" /></div>
        <div>
          <h2 className="text-lg font-bold text-white">{ar ? 'إدارة المحتوى' : 'Content Management'}</h2>
          <p className="mt-1 text-xs leading-6 text-[#A9959A]">{ar ? 'إضافة وتعديل المسلسلات والحلقات. الحفظ يتم وفق مخطط Firestore وبصلاحية الجلسة الإدارية المتحققة.' : 'Create and edit series and episodes using the Firestore schema and the verified admin session.'}</p>
        </div>
      </div>

      {(message || error) && <div role={error ? 'alert' : 'status'} className={`rounded-xl border p-3 text-xs ${error ? 'border-[#7F1D2D] bg-[#2A0B14] text-[#FDA4AF]' : 'border-[#1B4D30] bg-[#0D2818] text-[#86EFAC]'}`}>{error || message}</div>}

      <div className="rounded-2xl border border-[#3B2630] bg-[#160B11] p-4 space-y-3" data-testid="admin-existing-record-prefill">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-bold text-white">{ar ? 'تحميل سجل موجود للتعديل' : 'Load an Existing Record to Edit'}</h3>
            <p className="text-[11px] text-[#A9959A]">{ar ? 'قراءة مباشرة من Firestore؛ لا يتم تغيير البيانات بمجرد الاختيار.' : 'Reads the current Firestore data. Selecting a record does not write or change anything.'}</p>
          </div>
          <button type="button" disabled={catalogLoading} onClick={() => void loadExistingRecords()} className="rounded-xl bg-[#6B2338] px-3 py-2 text-xs font-bold text-white disabled:opacity-50">
            {catalogLoading ? (ar ? 'جارٍ التحميل…' : 'Loading…') : (ar ? 'تحميل السجلات' : 'Load Records')}
          </button>
        </div>
        {catalogSeries.length > 0 && <>
          <label className={labelClass}>{ar ? 'اختر المسلسل' : 'Select series'}
            <select className={fieldClass} value={selectedSeriesId} onChange={e => selectExistingSeries(e.target.value)}>
              <option value="">{ar ? '— اختر مسلسلًا —' : '— Select a series —'}</option>
              {catalogSeries.map(item => <option key={item.id} value={item.id}>{item.title} · {item.id}</option>)}
            </select>
          </label>
          {selectedSeriesId && <label className={labelClass}>{ar ? 'اختر الحلقة للتعديل' : 'Select episode to edit'}
            <select className={fieldClass} value={selectedEpisodeId} onChange={e => selectExistingEpisode(e.target.value)}>
              <option value="">{ar ? '— اختر حلقة —' : '— Select an episode —'}</option>
              {(catalogSeries.find(item => item.id === selectedSeriesId)?.episodes ?? []).map(item => <option key={item.id} value={item.id}>#{item.episodeNumber} · {item.title} · {item.id}</option>)}
            </select>
          </label>}
          {selectedSeriesId && <p className="text-[11px] text-[#A9959A]">{ar ? 'تم ملء نماذج المسلسل والحلقة والحقوق المتاحة. راجع الحقول قبل الحفظ.' : 'Available series, episode, and rights fields have been prefilled. Review every field before saving.'}</p>}
        </>}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <form className="rounded-2xl border border-[#321724] bg-[#160B11] p-4 space-y-3" onSubmit={e => { e.preventDefault(); void run(() => seriesMode === 'create' ? createAdminSeriesDraft(profile, series) : updateAdminSeriesDraft(profile, series.seriesId, series), ar ? 'تم حفظ بيانات المسلسل.' : 'Series saved.'); }}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="font-bold text-sm text-white">{ar ? 'بيانات المسلسل' : 'Series Details'}</h3>
            <div className="flex gap-1">
              <button type="button" onClick={() => setSeriesMode('create')} className={`rounded-lg px-2.5 py-1.5 text-[11px] ${seriesMode === 'create' ? 'bg-[#6B2338] text-white' : 'bg-[#24131B] text-[#BFAEB2]'}`}>{ar ? 'إضافة' : 'Create'}</button>
              <button type="button" onClick={() => setSeriesMode('update')} className={`rounded-lg px-2.5 py-1.5 text-[11px] ${seriesMode === 'update' ? 'bg-[#6B2338] text-white' : 'bg-[#24131B] text-[#BFAEB2]'}`}>{ar ? 'تعديل' : 'Edit'}</button>
            </div>
          </div>
          <label className={labelClass}>{ar ? 'معرّف المسلسل' : 'Series ID'}<input required className={fieldClass} value={series.seriesId} onChange={e => updateSeriesField('seriesId', e.target.value)} placeholder="series_example_01" /></label>
          <label className={labelClass}>{ar ? 'العنوان' : 'Title'}<input required maxLength={120} className={fieldClass} value={series.title} onChange={e => updateSeriesField('title', e.target.value)} /></label>
          <label className={labelClass}>{ar ? 'الوصف' : 'Description'}<textarea required maxLength={2500} rows={3} className={fieldClass} value={series.description} onChange={e => updateSeriesField('description', e.target.value)} /></label>
          <div className="grid grid-cols-2 gap-2">
            <label className={labelClass}>{ar ? 'التصنيف' : 'Category'}<select className={fieldClass} value={series.category} onChange={e => updateSeriesField('category', e.target.value as AdminSeriesDraftInput['category'])}>{['drama','action','romance','comedy','thriller'].map(x => <option key={x} value={x}>{x}</option>)}</select></label>
            <label className={labelClass}>{ar ? 'سنة الإصدار' : 'Release year'}<input type="number" min="1950" max="2100" className={fieldClass} value={series.releaseYear ?? ''} onChange={e => updateSeriesField('releaseYear', e.target.value ? Number(e.target.value) : undefined)} /></label>
          </div>
          <label className={labelClass}>{ar ? 'رابط الملصق (HTTPS)' : 'Poster URL (HTTPS)'}<input className={fieldClass} value={series.coverImageUrl ?? ''} onChange={e => updateSeriesField('coverImageUrl', e.target.value)} /></label>
          <div className="flex flex-wrap gap-4 text-xs text-[#D7C8CB]">
            <label className="flex items-center gap-2"><input type="checkbox" checked={series.isFeatured} onChange={e => updateSeriesField('isFeatured', e.target.checked)} />{ar ? 'مميز' : 'Featured'}</label>
            <label className="flex items-center gap-2"><input type="checkbox" checked={series.isExclusive} onChange={e => updateSeriesField('isExclusive', e.target.checked)} />{ar ? 'حصري' : 'Exclusive'}</label>
          </div>
          <button disabled={busy} className="inline-flex items-center gap-2 rounded-xl bg-[#8F263F] px-4 py-2.5 text-xs font-bold text-white disabled:opacity-50"><Save className="h-4 w-4" />{busy ? (ar ? 'جارٍ الحفظ…' : 'Saving…') : (ar ? 'حفظ المسلسل' : 'Save Series')}</button>
        </form>

        <form className="rounded-2xl border border-[#321724] bg-[#160B11] p-4 space-y-3" onSubmit={e => { e.preventDefault(); void run(() => saveAdminEpisode(profile, episodeSeriesId.trim(), episode, episodeMode), ar ? 'تم حفظ بيانات الحلقة.' : 'Episode saved.'); }}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="font-bold text-sm text-white">{ar ? 'إدارة الحلقات' : 'Episode Management'}</h3>
            <div className="flex gap-1">
              <button type="button" onClick={() => setEpisodeMode('create')} className={`rounded-lg px-2.5 py-1.5 text-[11px] ${episodeMode === 'create' ? 'bg-[#6B2338] text-white' : 'bg-[#24131B] text-[#BFAEB2]'}`}>{ar ? 'إضافة' : 'Create'}</button>
              <button type="button" onClick={() => setEpisodeMode('update')} className={`rounded-lg px-2.5 py-1.5 text-[11px] ${episodeMode === 'update' ? 'bg-[#6B2338] text-white' : 'bg-[#24131B] text-[#BFAEB2]'}`}>{ar ? 'تعديل' : 'Edit'}</button>
            </div>
          </div>
          <label className={labelClass}>{ar ? 'معرّف المسلسل الأب' : 'Parent Series ID'}<input required className={fieldClass} value={episodeSeriesId} onChange={e => setEpisodeSeriesId(e.target.value)} /></label>
          <div className="grid grid-cols-2 gap-2">
            <label className={labelClass}>{ar ? 'معرّف الحلقة' : 'Episode ID'}<input required className={fieldClass} value={episode.episodeId} onChange={e => updateEpisodeField('episodeId', e.target.value)} /></label>
            <label className={labelClass}>{ar ? 'رقم الحلقة' : 'Episode number'}<input required type="number" min="1" max="5000" className={fieldClass} value={episode.episodeNumber} onChange={e => updateEpisodeField('episodeNumber', Number(e.target.value))} /></label>
          </div>
          <label className={labelClass}>{ar ? 'عنوان الحلقة' : 'Episode title'}<input required maxLength={150} className={fieldClass} value={episode.title} onChange={e => updateEpisodeField('title', e.target.value)} /></label>
          <label className={labelClass}>{ar ? 'ملخص الحلقة' : 'Synopsis'}<textarea rows={2} maxLength={2500} className={fieldClass} value={episode.synopsis} onChange={e => updateEpisodeField('synopsis', e.target.value)} /></label>
          <div className="grid grid-cols-2 gap-2">
            <label className={labelClass}>{ar ? 'المدة بالثواني' : 'Duration seconds'}<input required type="number" min="1" max="14400" className={fieldClass} value={episode.durationSeconds} onChange={e => updateEpisodeField('durationSeconds', Number(e.target.value))} /></label>
            <label className={labelClass}>{ar ? 'صيغة المدة' : 'Duration label'}<input required maxLength={20} className={fieldClass} value={episode.durationLabel} onChange={e => updateEpisodeField('durationLabel', e.target.value)} /></label>
          </div>
          <label className={labelClass}>{ar ? 'رابط الفيديو الموثوق' : 'Trusted video URL'}<input className={fieldClass} value={episode.videoUrl} onChange={e => updateEpisodeField('videoUrl', e.target.value)} placeholder="https://res.cloudinary.com/…" /></label>
          <div className="flex flex-wrap gap-4 text-xs text-[#D7C8CB]">
            <label className="flex items-center gap-2"><input type="checkbox" checked={episode.isPublished} onChange={e => updateEpisodeField('isPublished', e.target.checked)} />{ar ? 'معتمدة للنشر' : 'Approved for publishing'}</label>
            <label className="flex items-center gap-2"><input type="checkbox" checked={episode.isLockedByDefault} onChange={e => { updateEpisodeField('isLockedByDefault', e.target.checked); updateEpisodeField('unlockCostCoins', e.target.checked ? Math.max(1, episode.unlockCostCoins) : 0); }} />{ar ? 'حلقة مقفلة' : 'Locked episode'}</label>
          </div>
          {episode.isLockedByDefault && <label className={labelClass}>{ar ? 'تكلفة الفتح بالنقاط' : 'Unlock cost (coins)'}<input type="number" min="1" max="10000" className={fieldClass} value={episode.unlockCostCoins} onChange={e => updateEpisodeField('unlockCostCoins', Number(e.target.value))} /></label>}
          <button disabled={busy} className="inline-flex items-center gap-2 rounded-xl bg-[#8F263F] px-4 py-2.5 text-xs font-bold text-white disabled:opacity-50"><Save className="h-4 w-4" />{ar ? 'حفظ الحلقة' : 'Save Episode'}</button>
        </form>
      </div>

      <div className="rounded-2xl border border-[#4B3419] bg-[#171109] p-4 space-y-3">
        <h3 className="text-sm font-bold text-[#FCD34D]">{ar ? 'النشر وسحب النشر' : 'Publish / Unpublish'}</h3>
        <p className="text-[11px] leading-5 text-[#B9A78D]">{ar ? 'يتم تنفيذ انتقالات الحالة خطوة بخطوة وبشكل ذري مع تحديث كل حلقة والعدادات. النشر النهائي يتطلب المالك الأساسي وحقوقاً سارية وحلقة معتمدة واحدة على الأقل.' : 'Transitions run step-by-step in atomic batches, synchronizing each episode and the parent counters. Final publication requires the Primary Owner, current rights, and at least one approved episode.'}</p>
        <label className={labelClass}>{ar ? 'معرّف المسلسل' : 'Series ID'}<input required className={fieldClass} value={lifecycleSeriesId} onChange={e => setLifecycleSeriesId(e.target.value)} /></label>
        <div className="flex flex-wrap gap-2">
          {profile.isPrimaryOwner && <button type="button" disabled={busy || !PUBLICATION_CONTROLS_ENABLED} onClick={() => void run(() => publishAdminSeries(profile, lifecycleSeriesId.trim()), ar ? 'اكتملت عملية النشر.' : 'Publication completed.')} className="rounded-xl bg-[#17613B] px-4 py-2.5 text-xs font-bold text-white disabled:opacity-50">{ar ? 'نشر المسلسل' : 'Publish Series'}</button>}
          <button type="button" disabled={busy || !PUBLICATION_CONTROLS_ENABLED} onClick={() => void run(() => unpublishAdminSeries(profile, lifecycleSeriesId.trim()), ar ? 'تم سحب النشر.' : 'Series unpublished.')} className="rounded-xl bg-[#7C2D12] px-4 py-2.5 text-xs font-bold text-white disabled:opacity-50">{ar ? 'سحب النشر' : 'Unpublish Series'}</button>
        </div>
      </div>

      {profile.isPrimaryOwner && <form className="rounded-2xl border border-[#5B3B18] bg-[#1A1209] p-4 space-y-3" onSubmit={e => { e.preventDefault(); void run(() => saveAdminSeriesRights(profile, rightsSeriesId.trim(), rights), ar ? 'تم حفظ وثيقة الحقوق.' : 'Rights document saved.'); }}>
        <div className="flex items-center gap-2 text-sm font-bold text-[#FCD34D]"><ShieldAlert className="h-4 w-4" />{ar ? 'وثيقة حقوق المسلسل — المالك الأساسي فقط' : 'Series Rights — Primary Owner Only'}</div>
        <label className={labelClass}>{ar ? 'معرّف المسلسل' : 'Series ID'}<input required className={fieldClass} value={rightsSeriesId} onChange={e => setRightsSeriesId(e.target.value)} /></label>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
          <label className={labelClass}>{ar ? 'صاحب الحقوق' : 'Rights holder'}<input required className={fieldClass} value={rights.rightsHolder} onChange={e => setRights({...rights, rightsHolder:e.target.value})} /></label>
          <label className={labelClass}>{ar ? 'نوع الترخيص' : 'License type'}<select className={fieldClass} value={rights.licenseType} onChange={e => setRights({...rights, licenseType:e.target.value as AdminSeriesRightsInput['licenseType']})}>{['original','exclusive_license','non_exclusive_license','creative_commons','public_domain'].map(x=><option key={x}>{x}</option>)}</select></label>
        </div>
        <label className={labelClass}>{ar ? 'رقم العقد' : 'Contract reference'}<input required className={fieldClass} value={rights.contractReferenceNumber} onChange={e => setRights({...rights, contractReferenceNumber:e.target.value})} /></label>
        <label className={labelClass}>{ar ? 'ملخص وشروط العقد (10–5000 حرف)' : 'Contract terms summary (10–5000 chars)'}<textarea required minLength={10} maxLength={5000} rows={3} className={fieldClass} value={rights.contractSummaryAndTerms} onChange={e => setRights({...rights, contractSummaryAndTerms:e.target.value})} /></label>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
          <label className={labelClass}>{ar ? 'المناطق المصرح بها' : 'Authorized regions'}<input required className={fieldClass} value={rights.authorizedRegions} onChange={e => setRights({...rights, authorizedRegions:e.target.value})} /></label>
          <label className={labelClass}>{ar ? 'بداية الترخيص (Epoch ms)' : 'License start (Epoch ms)'}<input required type="number" min="0" className={fieldClass} value={rights.licenseValidFromEpochMs} onChange={e => { setRights({...rights, licenseValidFromEpochMs:Number(e.target.value)}); setRightsRequiredFieldsMissing(false); }} /></label>
        </div>
        <label className={labelClass}>{ar ? 'انتهاء الترخيص (اختياري، اتركه فارغاً للدائم)' : 'License expiry (optional; blank means perpetual)'}<input type="number" min={rights.licenseValidFromEpochMs + 1} className={fieldClass} value={rights.licenseExpiresAtEpochMs ?? ''} onChange={e => setRights({...rights, licenseExpiresAtEpochMs:e.target.value ? Number(e.target.value) : null})} /></label>
        {rightsRequiredFieldsMissing && <p role="alert" className="text-xs text-[#FCD34D]">{ar ? 'بعض الحقول الإلزامية غير موجودة في السجل الحالي. أكملها يدوياً قبل الحفظ.' : 'The existing record is missing required fields. Complete them manually before saving.'}</p>}
        <button disabled={busy} className="inline-flex items-center gap-2 rounded-xl bg-[#8A5A16] px-4 py-2.5 text-xs font-bold text-white disabled:opacity-50"><Save className="h-4 w-4" />{ar ? 'حفظ الحقوق' : 'Save Rights'}</button>
      </form>}
      <p className="flex items-start gap-2 text-[11px] leading-5 text-[#A9959A]"><CheckCircle2 className="h-4 w-4 shrink-0 text-[#86EFAC]" />{ar ? 'الحفظ لا ينشر المحتوى تلقائياً. أزرار النشر وسحب النشر معطلة مؤقتاً حتى التحقق المستقل من قواعد Firestore المنشورة على بيئة الإنتاج.' : 'Saving does not publish content. Publish and unpublish remain disabled until deployed production Firestore rules are independently verified.'}</p>
    </section>
  );
};
