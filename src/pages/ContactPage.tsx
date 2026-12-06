import React, { useState } from 'react';
import { Mail, MapPin, Clock, CheckCircle2 } from 'lucide-react';
import { Language } from '../types/drama';
import { UI_TEXT } from '../data/translations';

interface ContactPageProps {
  lang: Language;
}

export const ContactPage: React.FC<ContactPageProps> = ({ lang }) => {
  const t = UI_TEXT[lang].contact;

  const [name, setName] = useState('');
  const [organization, setOrganization] = useState('');
  const [email, setEmail] = useState('');
  const [inquiryType, setInquiryType] = useState<
    'exclusive' | 'revenue_share' | 'coproduction' | 'general'
  >('exclusive');
  const [catalogLink, setCatalogLink] = useState('');
  const [message, setMessage] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [submitted, setSubmitted] = useState(false);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

    if (!name.trim() || !organization.trim() || !message.trim()) {
      setErrorMsg(
        lang === 'en'
          ? 'Please complete your name, organization, and project overview.'
          : 'يرجى استكمال الاسم، المؤسسة، وملخص المشروع.'
      );
      return;
    }

    if (!emailRegex.test(email.trim())) {
      setErrorMsg(
        lang === 'en'
          ? 'Please enter a valid business email address.'
          : 'يرجى إدخال عنوان بريد إلكتروني صحيح.'
      );
      return;
    }

    setErrorMsg('');
    setSubmitted(true);
  };

  const mailtoHref = `mailto:licensing@dramaplusapp.com?subject=${encodeURIComponent(
    `[Drama Plus Licensing Inquiry] ${organization || name}`
  )}&body=${encodeURIComponent(
    `Name: ${name}\nOrganization: ${organization}\nEmail: ${email}\nFramework: ${t.inquiryTypes[inquiryType]}\nCatalog Reference: ${catalogLink || 'N/A'}\n\nOverview:\n${message}`
  )}`;

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-12 space-y-12">
      {/* Page Header */}
      <header className="space-y-4 border-b border-[#261015] pb-8 max-w-3xl">
        <div className="text-xs font-medium text-[#D97706]">{t.kicker}</div>
        <h1 className="font-display text-3xl sm:text-5xl font-bold text-white">
          {t.title}
        </h1>
        <p className="text-base text-[#D4C5C7] leading-relaxed">{t.subtitle}</p>
      </header>

      {/* Main Split: Direct Kuwait City Desk Info (5 cols) + Partnership Dossier Form (7 cols) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
        {/* Direct Desk Column */}
        <div className="lg:col-span-5 space-y-6 bg-[#100609] border border-[#281117] p-7 rounded-lg">
          <h2 className="font-display text-xl font-bold text-white">
            {t.directDeskTitle}
          </h2>

          <div className="space-y-5 pt-2">
            <div className="flex items-start gap-3.5">
              <Mail className="w-5 h-5 text-[#C81E32] shrink-0 mt-0.5" />
              <div className="min-w-0">
                <div className="text-xs text-[#8F7A7E] mb-1">
                  {t.emailLabel}
                </div>
                <a
                  href="mailto:licensing@dramaplusapp.com"
                  dir="ltr"
                  className="text-sm sm:text-base font-mono-tabular font-semibold text-[#F59E0B] hover:underline break-all sm:break-normal"
                >
                  licensing@dramaplusapp.com
                </a>
              </div>
            </div>

            <div className="flex items-start gap-3.5">
              <Mail className="w-5 h-5 text-[#C81E32] shrink-0 mt-0.5" />
              <div className="min-w-0">
                <div className="text-xs text-[#8F7A7E] mb-1">
                  {t.supportEmailLabel}
                </div>
                <a
                  href="mailto:support@dramaplusapp.com"
                  dir="ltr"
                  className="text-sm sm:text-base font-mono-tabular font-semibold text-[#F87171] hover:underline break-all sm:break-normal"
                >
                  support@dramaplusapp.com
                </a>
              </div>
            </div>

            <div className="flex items-start gap-3.5">
              <MapPin className="w-5 h-5 text-[#C81E32] shrink-0 mt-0.5" />
              <div>
                <div className="text-xs text-[#8F7A7E] mb-1">
                  {t.hqAddressLabel}
                </div>
                <div className="text-sm font-medium text-white">
                  {t.hqAddressValue}
                </div>
              </div>
            </div>

            <div className="flex items-start gap-3.5">
              <Clock className="w-5 h-5 text-[#C81E32] shrink-0 mt-0.5" />
              <div>
                <div className="text-xs text-[#8F7A7E] mb-1">
                  {t.businessHoursLabel}
                </div>
                <div className="text-sm font-medium text-white">
                  {t.businessHoursValue}
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Form Column */}
        <div className="lg:col-span-7 bg-[#100609] border border-[#281117] p-7 sm:p-8 rounded-lg">
          {submitted ? (
            <div className="py-8 space-y-5">
              <div className="flex items-center gap-3 text-[#F59E0B]">
                <CheckCircle2 className="w-7 h-7 shrink-0" />
                <h2 className="font-display text-2xl font-bold text-white">
                  {t.successTitle}
                </h2>
              </div>
              <p className="text-sm text-[#D4C5C7] leading-relaxed">
                {t.successBody}
              </p>
              <div className="p-4 rounded bg-[#080405] border border-[#240F14] text-xs font-mono-tabular text-[#B8A6A9] space-y-1">
                <div>
                  {t.nameLabel}: {name} ({organization})
                </div>
                <div>
                  {t.emailInputLabel}: {email}
                </div>
                <div>
                  {t.inquiryTypeLabel}: {t.inquiryTypes[inquiryType]}
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-4 pt-2">
                <a
                  href={mailtoHref}
                  className="px-5 py-2.5 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-xs font-semibold transition-colors"
                >
                  {lang === 'en'
                    ? 'Open in Email Client (licensing@dramaplusapp.com)'
                    : 'فتح في تطبيق البريد (licensing@dramaplusapp.com)'}
                </a>
                <button
                  type="button"
                  onClick={() => {
                    setSubmitted(false);
                    setName('');
                    setOrganization('');
                    setEmail('');
                    setCatalogLink('');
                    setMessage('');
                  }}
                  className="text-xs font-medium text-[#B8A6A9] hover:text-white cursor-pointer"
                >
                  {t.sendAnother}
                </button>
              </div>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-5" noValidate>
              <h2 className="font-display text-xl font-bold text-white">
                {t.formTitle}
              </h2>

              {errorMsg && (
                <div
                  role="alert"
                  className="p-3.5 rounded bg-[#2A0A10] border border-[#C81E32] text-xs text-white"
                >
                  {errorMsg}
                </div>
              )}

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label className="block text-xs font-medium text-[#D4C5C7]">
                    {t.nameLabel} *
                  </label>
                  <input
                    type="text"
                    required
                    value={name}
                    onChange={(e) => setName(e.target.value)}
                    placeholder={t.namePlaceholder}
                    className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none"
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-medium text-[#D4C5C7]">
                    {t.organizationLabel} *
                  </label>
                  <input
                    type="text"
                    required
                    value={organization}
                    onChange={(e) => setOrganization(e.target.value)}
                    placeholder={t.organizationPlaceholder}
                    className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label className="block text-xs font-medium text-[#D4C5C7]">
                    {t.emailInputLabel} *
                  </label>
                  <input
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder={t.emailPlaceholder}
                    className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none"
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-medium text-[#D4C5C7]">
                    {t.inquiryTypeLabel}
                  </label>
                  <select
                    value={inquiryType}
                    onChange={(e) =>
                      setInquiryType(
                        e.target.value as
                          | 'exclusive'
                          | 'revenue_share'
                          | 'coproduction'
                          | 'general'
                      )
                    }
                    className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white focus:outline-none"
                  >
                    <option value="exclusive">
                      {t.inquiryTypes.exclusive}
                    </option>
                    <option value="revenue_share">
                      {t.inquiryTypes.revenue_share}
                    </option>
                    <option value="coproduction">
                      {t.inquiryTypes.coproduction}
                    </option>
                    <option value="general">{t.inquiryTypes.general}</option>
                  </select>
                </div>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-[#D4C5C7]">
                  {t.catalogLinkLabel}
                </label>
                <input
                  type="text"
                  value={catalogLink}
                  onChange={(e) => setCatalogLink(e.target.value)}
                  placeholder={t.catalogLinkPlaceholder}
                  className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none"
                />
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-[#D4C5C7]">
                  {t.messageLabel} *
                </label>
                <textarea
                  rows={4}
                  required
                  value={message}
                  onChange={(e) => setMessage(e.target.value)}
                  placeholder={t.messagePlaceholder}
                  className="w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md px-3.5 py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none"
                />
              </div>

              <button
                type="submit"
                className="px-6 py-3 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold transition-colors cursor-pointer"
              >
                {t.submitButton}
              </button>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};
