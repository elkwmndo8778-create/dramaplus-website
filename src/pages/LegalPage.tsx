import React, { useState, useEffect } from 'react';
import { Language } from '../types/drama';
import { UI_TEXT } from '../data/translations';

interface LegalPageProps {
  lang: Language;
  initialSection?: 'privacy' | 'terms';
}

export const LegalPage: React.FC<LegalPageProps> = ({
  lang,
  initialSection = 'privacy',
}) => {
  const t = UI_TEXT[lang].legal;
  const [activeTab, setActiveTab] = useState<'privacy' | 'terms'>(
    initialSection
  );

  useEffect(() => {
    setActiveTab(initialSection);
  }, [initialSection]);

  return (
    <div className="max-w-[1040px] mx-auto px-4 sm:px-8 py-12 space-y-10">
      {/* Header */}
      <header className="space-y-3 border-b border-[#261015] pb-8">
        <div className="text-xs font-medium text-[#D97706]">{t.kicker}</div>
        <h1 className="font-display text-3xl sm:text-4xl font-bold text-white">
          {t.title}
        </h1>
        <p className="text-sm text-[#B8A6A9]">{t.subtitle}</p>
        <p className="text-xs font-mono-tabular text-[#8F7A7E] pt-1">
          {t.lastUpdated}
        </p>
      </header>

      {/* Interactive Segmented Tab Bar */}
      <div className="flex items-center gap-2 bg-[#110609] p-1.5 rounded-lg border border-[#281117] w-fit">
        <button
          type="button"
          onClick={() => setActiveTab('privacy')}
          className={`px-4 py-2 rounded-md text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
            activeTab === 'privacy'
              ? 'bg-[#C81E32] text-white'
              : 'text-[#B8A6A9] hover:text-white'
          }`}
        >
          {t.privacyTab}
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('terms')}
          className={`px-4 py-2 rounded-md text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
            activeTab === 'terms'
              ? 'bg-[#C81E32] text-white'
              : 'text-[#B8A6A9] hover:text-white'
          }`}
        >
          {t.termsTab}
        </button>
      </div>

      {/* Document Content Container */}
      {activeTab === 'privacy' ? (
        <article className="p-7 sm:p-10 rounded-lg bg-[#100609] border border-[#281117] space-y-6 text-sm text-[#D4C5C7] leading-relaxed">
          {lang === 'en' ? (
            <>
              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  1. Overview & Data Stewardship
                </h2>
                <p>
                  Drama Plus (dramaplusapp.com), headquartered in Kuwait City,
                  State of Kuwait, respects the privacy of viewers, production
                  partners, and licensing representatives interacting with our
                  digital short-drama distribution platform. This Privacy Policy
                  outlines how information is handled across our public catalog
                  and corporate communications channels.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  2. Information Collected
                </h2>
                <p>
                  Our public demonstration and catalog platform operates without
                  requiring viewer registration or payment credentials. When
                  production companies or rights holders submit an inquiry via
                  our partnership contact form or email{' '}
                  <span className="text-white font-mono-tabular">
                    licensing@dramaplusapp.com
                  </span>
                  , we process only the business contact details, company
                  affiliation, and catalog metadata voluntarily provided for
                  acquisition evaluation.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  3. Technical & Playback Preferences
                </h2>
                <p>
                  To deliver a consistent bilingual viewing experience, the
                  platform stores non-identifying interface preferences—such as
                  selected display language (Arabic RTL or English LTR),
                  subtitle display mode, and aspect ratio framing—locally within
                  your browser session. We do not sell or broker user data to
                  third-party advertising networks.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  4. Data Security & Rights Inquiries
                </h2>
                <p>
                  All corporate licensing correspondence is retained solely for
                  contractual evaluation and rights verification. To request
                  updates or deletion of submitted B2B partnership dossiers,
                  contact our Kuwait City office at{' '}
                  <a
                    href="mailto:licensing@dramaplusapp.com"
                    className="text-[#F59E0B] hover:underline"
                  >
                    licensing@dramaplusapp.com
                  </a>
                  .
                </p>
              </div>
            </>
          ) : (
            <>
              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  1. نظرة عامة وحوكمة البيانات
                </h2>
                <p>
                  تلتزم منصة دراما بلس (dramaplusapp.com)، ومقرها الرئيسي في
                  مدينة الكويت بدولة الكويت، بحماية خصوصية المشاهدين وشركاء
                  الإنتاج وممثلي شركات التوزيع المتعاملين مع منصتنا الرقمية
                  للدراما القصيرة. توضح سياسة الخصوصية هذه كيفية التعامل مع
                  البيانات عبر الكتالوج العام وقنوات التواصل المؤسسي.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  2. المعلومات التي يتم جمعها
                </h2>
                <p>
                  تعمل واجهة استعراض الكتالوج العام دون المطالبة بإنشاء حسابات
                  شخصية أو إدخال بيانات دفع. وعند قيام شركات الإنتاج أو أصحاب
                  الحقوق بإرسال طلب شراكة عبر نموذج التواصل أو البريد الرسمي{' '}
                  <span className="text-white font-mono-tabular">
                    licensing@dramaplusapp.com
                  </span>
                  ، فإننا نعالج فقط بيانات الاتصال المهنية واسم المؤسسة وملخصات
                  الأعمال المقدمة طوعاً لأغراض تقييم الاستحواذ.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  3. التفضيلات الفنية وإعدادات العرض
                </h2>
                <p>
                  لتوفير تجربة تصفح ثنائية اللغة متسقة، تحتفظ المنصة محلياً في
                  متصفحك بتفضيلات الواجهة غير التعريفية مثل اللغة المختارة
                  (العربية أو الإنجليزية)، وضع عرض الترجمة، ونسبة أبعاد المشغل.
                  لا نقوم ببيع أو مشاركة أي بيانات مع شبكات إعلانية خارجية.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  4. أمن البيانات والتواصل القانوني
                </h2>
                <p>
                  تُحفظ مراسلات الترخيص المؤسسية حصراً لأغراض التقييم التعاقدي
                  والتحقق من سلسلة الحقوق. لطلب تحديث أو حذف أي ملف شراكة مقدم،
                  يرجى مراسلة مكتبنا في مدينة الكويت عبر{' '}
                  <a
                    href="mailto:licensing@dramaplusapp.com"
                    className="text-[#F59E0B] hover:underline"
                  >
                    licensing@dramaplusapp.com
                  </a>
                  .
                </p>
              </div>
            </>
          )}
        </article>
      ) : (
        <article className="p-7 sm:p-10 rounded-lg bg-[#100609] border border-[#281117] space-y-6 text-sm text-[#D4C5C7] leading-relaxed">
          {lang === 'en' ? (
            <>
              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  1. Platform Scope & Demonstration Notice
                </h2>
                <p>
                  Drama Plus operates as a digital short-drama distribution and
                  streaming network. All catalog entries, synopses, poster
                  visuals, and interactive scene previews displayed in this
                  public environment are clearly designated as demonstration
                  sample content illustrating the platform’s bilingual
                  distribution architecture.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  2. Content Licensing & Intellectual Property
                </h2>
                <p>
                  Drama Plus distributes short-form serialized dramas through
                  formal exclusive territorial licensing and non-exclusive
                  revenue-sharing agreements with production companies and
                  verified content rights holders. All trademarks, series titles,
                  scripts, and visual masters remain the protected intellectual
                  property of Drama Plus or its respective licensing partners.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  3. Permitted Use & Restrictions
                </h2>
                <p>
                  Visitors may browse the catalog, inspect series dossiers, and
                  interact with episode previews for personal or B2B evaluation
                  purposes. Unauthorized scraping, redistribution, commercial
                  rebroadcasting, or modification of platform assets is strictly
                  prohibited.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  4. Governing Law & Licensing Contact
                </h2>
                <p>
                  These Terms of Use are governed by the laws of the State of
                  Kuwait. All notices regarding copyright, territorial
                  distribution clearance, or commercial syndication should be
                  directed to{' '}
                  <a
                    href="mailto:licensing@dramaplusapp.com"
                    className="text-[#F59E0B] hover:underline"
                  >
                    licensing@dramaplusapp.com
                  </a>
                  .
                </p>
              </div>
            </>
          ) : (
            <>
              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  1. نطاق المنصة وإشعار المحتوى التوضيحي
                </h2>
                <p>
                  تعمل دراما بلس كشبكة رقمية لتوزيع وبث الدراما القصيرة. كافة
                  العناوين والملخصات والملصقات والمعاينات التفاعلية المعروضة في
                  هذه البيئة مصنفة بوضوح كمحتوى نموذجي توضيحي يبرز قدرات المنصة
                  في العرض والتوطين ثنائي اللغة.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  2. ترخيص المحتوى والملكية الفكرية
                </h2>
                <p>
                  توزع دراما بلس المسلسلات الدرامية القصيرة بموجب اتفاقيات ترخيص
                  إقليمي حصري وعقود غير حصرية لتقاسم الإيرادات مع شركات الإنتاج
                  وأصحاب الحقوق المعتمدين. تظل جميع العلامات التجارية وعناوين
                  المسلسلات والنصوص والأصول البصرية ملكية فكرية محمية لدراما بلس
                  أو لشركائها المرخصين.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  3. الاستخدام المسموح والقيود
                </h2>
                <p>
                  يحق للزوار تصفح الكتالوج واستعراض ملفات الأعمال وتجربة مشغل
                  المعاينات لأغراض المشاهدة أو التقييم المهني. يُحظر تماماً نسخ
                  أو إعادة توزيع أو بث أي من أصول المنصة لأغراض تجارية دون تصريح
                  خطي مسبق.
                </p>
              </div>

              <div className="space-y-2">
                <h2 className="font-display text-xl font-bold text-white">
                  4. القانون الواجب التطبيق والتواصل الرسمي
                </h2>
                <p>
                  تخضع شروط الاستخدام هذه للقوانين المعمول بها في دولة الكويت.
                  تُوجه كافة المراسلات المتعلقة بحقوق الملكية الفكرية أو تراخيص
                  التوزيع الإقليمي إلى{' '}
                  <a
                    href="mailto:licensing@dramaplusapp.com"
                    className="text-[#F59E0B] hover:underline"
                  >
                    licensing@dramaplusapp.com
                  </a>
                  .
                </p>
              </div>
            </>
          )}
        </article>
      )}
    </div>
  );
};
