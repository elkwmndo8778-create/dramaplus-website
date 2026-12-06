import { Language } from '../types/drama';

export const UI_TEXT: Record<
  Language,
  {
    brandName: string;
    nav: {
      home: string;
      discover: string;
      partnerships: string;
      about: string;
      contact: string;
      switchLang: string;
    };
    demoBanner: string;
    hero: {
      kicker: string;
      featuredLabel: string;
      watchFirstEpisode: string;
      viewSeriesDetails: string;
      exploreCatalog: string;
      partnerWithUs: string;
    };
    home: {
      featuredSectionTitle: string;
      featuredSectionSubtitle: string;
      latestSectionTitle: string;
      latestSectionSubtitle: string;
      categoriesSectionTitle: string;
      categoriesSectionSubtitle: string;
      b2bCalloutTitle: string;
      b2bCalloutBody: string;
      b2bCalloutAction: string;
      viewAllCatalog: string;
    };
    discover: {
      title: string;
      subtitle: string;
      searchPlaceholder: string;
      genreFilterLabel: string;
      licensingFilterLabel: string;
      allLicensing: string;
      exclusiveLicensing: string;
      revenueShareLicensing: string;
      resultsCount: (count: number) => string;
      resetFilters: string;
      noResultsTitle: string;
      noResultsBody: string;
    };
    details: {
      backToCatalog: string;
      watchNow: string;
      synopsisTitle: string;
      episodesTitle: string;
      productionSpecsTitle: string;
      originLabel: string;
      studioLabel: string;
      directorLabel: string;
      castLabel: string;
      licensingModelLabel: string;
      audioSubtitlesLabel: string;
      formatLabel: string;
      episodePrefix: string;
      playEpisode: string;
      demoCatalogNotice: string;
    };
    watch: {
      backToSeries: string;
      demoPlayerNotice: string;
      episodeListTitle: string;
      nowPlaying: string;
      sceneLocationLabel: string;
      aspectModeCinema: string;
      aspectModeVertical: string;
      subtitlesLangLabel: string;
      subtitlesBoth: string;
      subtitlesAr: string;
      subtitlesEn: string;
      subtitlesOff: string;
      speedLabel: string;
      prevEpisode: string;
      nextEpisode: string;
      synopsisHeading: string;
      licensingInquiries: string;
    };
    partnerships: {
      kicker: string;
      title: string;
      subtitle: string;
      modelsTitle: string;
      model1Title: string;
      model1Body: string;
      model1Meta: string;
      model2Title: string;
      model2Body: string;
      model2Meta: string;
      model3Title: string;
      model3Body: string;
      model3Meta: string;
      workflowTitle: string;
      step1Title: string;
      step1Body: string;
      step2Title: string;
      step2Body: string;
      step3Title: string;
      step3Body: string;
      specsTitle: string;
      specFormat: string;
      specEpisodeLength: string;
      specSeriesArc: string;
      specRights: string;
      ctaTitle: string;
      ctaBody: string;
      ctaButton: string;
    };
    about: {
      kicker: string;
      title: string;
      subtitle: string;
      missionTitle: string;
      missionBody: string;
      kuwaitHubTitle: string;
      kuwaitHubBody: string;
      standardsTitle: string;
      standard1Title: string;
      standard1Body: string;
      standard2Title: string;
      standard2Body: string;
      standard3Title: string;
      standard3Body: string;
      corporateFactsTitle: string;
      hqLabel: string;
      hqValue: string;
      domainLabel: string;
      domainValue: string;
      licensingDeskLabel: string;
      businessModelLabel: string;
      businessModelValue: string;
    };
    contact: {
      kicker: string;
      title: string;
      subtitle: string;
      directDeskTitle: string;
      emailLabel: string;
      hqAddressLabel: string;
      hqAddressValue: string;
      businessHoursLabel: string;
      businessHoursValue: string;
      formTitle: string;
      nameLabel: string;
      namePlaceholder: string;
      organizationLabel: string;
      organizationPlaceholder: string;
      emailInputLabel: string;
      emailPlaceholder: string;
      inquiryTypeLabel: string;
      inquiryTypes: {
        exclusive: string;
        revenue_share: string;
        coproduction: string;
        general: string;
      };
      catalogLinkLabel: string;
      catalogLinkPlaceholder: string;
      messageLabel: string;
      messagePlaceholder: string;
      submitButton: string;
      successTitle: string;
      successBody: string;
      sendAnother: string;
    };
    legal: {
      kicker: string;
      title: string;
      subtitle: string;
      privacyTab: string;
      termsTab: string;
      lastUpdated: string;
    };
    footer: {
      tagline: string;
      headquarters: string;
      navigation: string;
      legalAndPolicy: string;
      privacyPolicy: string;
      termsOfService: string;
      licensingContact: string;
      copyright: string;
      demoDisclaimer: string;
    };
  }
> = {
  en: {
    brandName: 'Drama Plus',
    nav: {
      home: 'Home',
      discover: 'Discover',
      partnerships: 'Partnerships',
      about: 'About',
      contact: 'Contact',
      switchLang: 'العربية',
    },
    demoBanner:
      'Demonstration Catalog Notice · All titles, posters, and interactive episode previews represent sample distribution content.',
    hero: {
      kicker: 'Kuwait City · Short-Drama Distribution & Streaming Network',
      featuredLabel: 'Featured Demonstration Series',
      watchFirstEpisode: 'Watch Episode 01',
      viewSeriesDetails: 'Series Dossier',
      exploreCatalog: 'Explore Catalog',
      partnerWithUs: 'Licensing & Distribution',
    },
    home: {
      featuredSectionTitle: 'Featured Short Dramas',
      featuredSectionSubtitle:
        'High-retention serialized narratives engineered for vertical mobile viewing and widescreen cinema presentation.',
      latestSectionTitle: 'Latest Demonstration Releases',
      latestSectionSubtitle:
        'Recently onboarded sample titles showcasing multi-episode pacing and bilingual Arabic-English localization.',
      categoriesSectionTitle: 'Curated Drama Categories',
      categoriesSectionSubtitle:
        'Select a narrative vertical to filter the Drama Plus demonstration catalog.',
      b2bCalloutTitle: 'Distribute Your Short-Drama Catalog with Drama Plus',
      b2bCalloutBody:
        'We partner directly with production houses and verified content rights holders across the Gulf, MENA, and international markets through transparent exclusive licensing and non-exclusive revenue-sharing agreements.',
      b2bCalloutAction: 'Review Partnership Frameworks',
      viewAllCatalog: 'Browse Full Catalog',
    },
    discover: {
      title: 'Discover Short Dramas',
      subtitle:
        'Search and filter the Drama Plus sample distribution catalog by genre, licensing structure, or production keywords.',
      searchPlaceholder: 'Search by title, director, theme, or cast...',
      genreFilterLabel: 'Genre',
      licensingFilterLabel: 'Distribution Model',
      allLicensing: 'All Agreements',
      exclusiveLicensing: 'Exclusive License',
      revenueShareLicensing: 'Revenue Share',
      resultsCount: (count: number) =>
        `Showing ${count} demonstration ${count === 1 ? 'series' : 'series'}`,
      resetFilters: 'Reset Filters',
      noResultsTitle: 'No matching drama series found',
      noResultsBody:
        'Adjust your search keywords or reset active genre and licensing filters to view all sample titles.',
    },
    details: {
      backToCatalog: 'Back to Catalog',
      watchNow: 'Start Episode 01',
      synopsisTitle: 'Series Synopsis',
      episodesTitle: 'Episode Guide & Interactive Previews',
      productionSpecsTitle: 'Distribution & Production Dossier',
      originLabel: 'Origin Territory',
      studioLabel: 'Production Partner',
      directorLabel: 'Director',
      castLabel: 'Principal Cast',
      licensingModelLabel: 'Distribution Agreement',
      audioSubtitlesLabel: 'Audio & Subtitles',
      formatLabel: 'Delivery Masters',
      episodePrefix: 'Episode',
      playEpisode: 'Watch Preview',
      demoCatalogNotice:
        'Demonstration Sample Entry · Metadata and interactive scene preview provided for catalog evaluation.',
    },
    watch: {
      backToSeries: 'Back to Series Dossier',
      demoPlayerNotice:
        'Interactive Cinema Preview Engine · Sample Catalog Demonstration (No external video streams)',
      episodeListTitle: 'Series Episodes',
      nowPlaying: 'Now Previewing',
      sceneLocationLabel: 'Scene Setting',
      aspectModeCinema: '16:9 Cinema',
      aspectModeVertical: '9:16 Vertical',
      subtitlesLangLabel: 'Subtitles',
      subtitlesBoth: 'AR + EN',
      subtitlesAr: 'العربية',
      subtitlesEn: 'English',
      subtitlesOff: 'Off',
      speedLabel: 'Speed',
      prevEpisode: 'Previous Episode',
      nextEpisode: 'Next Episode',
      synopsisHeading: 'Episode Synopsis',
      licensingInquiries: 'Inquire About Territorial Licensing',
    },
    partnerships: {
      kicker: 'Content Acquisition & Syndication · Kuwait City',
      title: 'Licensing & Revenue-Sharing Partnerships',
      subtitle:
        'Drama Plus collaborates with established studios, independent producers, and rights holders to monetize serialized short dramas across regional and global digital audiences.',
      modelsTitle: 'Commercial Distribution Frameworks',
      model1Title: '01. Exclusive Territorial Licensing',
      model1Body:
        'Fixed-term exclusive digital distribution rights for MENA or global territories with structured upfront licensing fees and dedicated bilingual marketing localization.',
      model1Meta: '12–36 Month Terms · Full Arabic/English Localization · Priority Hero Placement',
      model2Title: '02. Non-Exclusive Revenue Sharing',
      model2Body:
        'Retain underlying IP ownership while expanding audience reach. Transparent quarterly reporting based on verified episode completion and engagement share.',
      model2Meta: 'Non-Exclusive Windowing · Quarterly Settlement Statements · Direct Studio Reporting',
      model3Title: '03. Co-Development & Format Localization',
      model3Body:
        'Strategic post-production, Arabic dialect subtitling/dubbing, and 9:16 vertical re-framing for international short-drama catalogs entering GCC markets.',
      model3Meta: 'GCC Cultural Adaptation · Dual-Aspect Mastering · Rights Clearance Verification',
      workflowTitle: 'Acquisition & Onboarding Workflow',
      step1Title: '01. Rights & Chain-of-Title Verification',
      step1Body:
        'Submit series synopsis, episode count, territorial availability, and chain-of-title documentation to our Kuwait City licensing desk.',
      step2Title: '02. Technical QC & Bilingual Mastering',
      step2Body:
        'Our editorial team reviews audio mix levels, subtitle synchronization (Arabic & English), and multi-aspect framing compliance.',
      step3Title: '03. Contract Execution & Platform Release',
      step3Body:
        'Upon agreement signature, titles are scheduled for curated release with full rights protection and periodic performance statements.',
      specsTitle: 'Technical & Editorial Delivery Standards',
      specFormat: 'Aspect Ratio: Native 9:16 Vertical (1080×1920) or 16:9 Cinema Master (3840×2160)',
      specEpisodeLength: 'Episode Duration: 90 to 180 seconds per micro-episode',
      specSeriesArc: 'Season Structure: 5 to 60 serialized episodes per complete narrative arc',
      specRights: 'Documentation: Verified distribution chain-of-title and music cue sheets required',
      ctaTitle: 'Submit Your Catalog for Acquisition Review',
      ctaBody:
        'Contact our licensing acquisitions desk directly at licensing@dramaplusapp.com or submit a partnership dossier.',
      ctaButton: 'Contact Licensing Desk',
    },
    about: {
      kicker: 'Corporate Profile · dramaplusapp.com',
      title: 'About Drama Plus',
      subtitle:
        'Headquartered in Kuwait City, Drama Plus is a specialized digital distribution and streaming platform dedicated to high-craft short-form serialized drama.',
      missionTitle: 'Why Short-Form Serialized Drama',
      missionBody:
        'Modern audiences demand cinema-grade storytelling engineered for contemporary viewing habits. Drama Plus bridges theatrical production values—disciplined lighting, compelling performances, and tight script structure—with concise two-to-three-minute episodes built for mobile and cross-device viewing.',
      kuwaitHubTitle: 'Rooted in Kuwait City, Built for MENA & Beyond',
      kuwaitHubBody:
        'Operating from Kuwait City, a historic crossroads for Gulf dramatic arts and television production, Drama Plus champions regional storytelling while partnering with international rights holders to bring diverse serialized narratives to bilingual Arabic and English audiences.',
      standardsTitle: 'Platform Principles',
      standard1Title: '01. Verified Rights & Creator Respect',
      standard1Body:
        'Every title distributed on Drama Plus operates under clear contractual licensing or revenue-sharing agreements with verified rights holders.',
      standard2Title: '02. Bilingual Native Experience',
      standard2Body:
        'Designed from the ground up for seamless Arabic (RTL) and English (LTR) navigation, subtitling, and editorial curation.',
      standard3Title: '03. Mobile-First Cinematic Craft',
      standard3Body:
        'Optimized delivery architecture that respects both vertical mobile ergonomics and widescreen visual composition.',
      corporateFactsTitle: 'Corporate Directory',
      hqLabel: 'Headquarters',
      hqValue: 'Kuwait City, State of Kuwait',
      domainLabel: 'Official Domain',
      domainValue: 'dramaplusapp.com',
      licensingDeskLabel: 'Licensing & Acquisitions',
      businessModelLabel: 'Commercial Model',
      businessModelValue: 'B2B Content Licensing & Revenue-Sharing Distribution',
    },
    contact: {
      kicker: 'Acquisitions & Corporate Communications',
      title: 'Contact Drama Plus',
      subtitle:
        'For content licensing proposals, production partnerships, distribution inquiries, or press communications, reach our Kuwait City team.',
      directDeskTitle: 'Direct Licensing & Corporate Desk',
      emailLabel: 'Official Licensing Email',
      hqAddressLabel: 'Headquarters Location',
      hqAddressValue: 'Kuwait City, State of Kuwait',
      businessHoursLabel: 'Operating Hours',
      businessHoursValue: 'Sunday – Thursday · 09:00 – 17:00 (AST / GMT+3)',
      formTitle: 'Send a Licensing or Partnership Inquiry',
      nameLabel: 'Full Name',
      namePlaceholder: 'Enter your full name',
      organizationLabel: 'Production Company / Organization',
      organizationPlaceholder: 'Studio or rights-holding entity',
      emailInputLabel: 'Business Email',
      emailPlaceholder: 'name@company.com',
      inquiryTypeLabel: 'Partnership Framework',
      inquiryTypes: {
        exclusive: 'Exclusive Content Licensing',
        revenue_share: 'Non-Exclusive Revenue Sharing',
        coproduction: 'Co-Production & Localization',
        general: 'General Corporate Inquiry',
      },
      catalogLinkLabel: 'Catalog / Screener Dossier Reference (Optional)',
      catalogLinkPlaceholder: 'Portfolio URL or catalog title reference',
      messageLabel: 'Project Overview & Rights Territory',
      messagePlaceholder:
        'Describe your series format, episode count, available territories, and preferred partnership model...',
      submitButton: 'Prepare & Submit Inquiry',
      successTitle: 'Inquiry Dossier Logged',
      successBody:
        'Your partnership inquiry has been formatted for our acquisitions desk. You may also email your formal deck directly to licensing@dramaplusapp.com.',
      sendAnother: 'Submit Another Inquiry',
    },
    legal: {
      kicker: 'Governance & Compliance · dramaplusapp.com',
      title: 'Privacy Policy & Terms of Use',
      subtitle:
        'Regulatory, intellectual property, and data privacy standards governing the Drama Plus digital distribution platform.',
      privacyTab: 'Privacy Policy',
      termsTab: 'Terms of Use & Licensing Notice',
      lastUpdated: 'Effective Date: December 2026 · Jurisdiction: State of Kuwait',
    },
    footer: {
      tagline:
        'Digital short-drama distribution and streaming platform partnering with production companies and content rights holders through licensing and revenue-sharing agreements.',
      headquarters: 'Headquarters: Kuwait City, Kuwait',
      navigation: 'Platform Navigation',
      legalAndPolicy: 'Governance & Legal',
      privacyPolicy: 'Privacy Policy',
      termsOfService: 'Terms of Use',
      licensingContact: 'Licensing Desk',
      copyright: '© 2026 Drama Plus (dramaplusapp.com). All rights reserved.',
      demoDisclaimer:
        'Demonstration Environment: Catalog entries and interactive previews represent sample content for platform demonstration.',
    },
  },
  ar: {
    brandName: 'دراما بلس',
    nav: {
      home: 'الرئيسية',
      discover: 'استكشف',
      partnerships: 'الشراكات',
      about: 'عن المنصة',
      contact: 'تواصل معنا',
      switchLang: 'English',
    },
    demoBanner:
      'تنويه كتالوج العرض التوضيحي · جميع العناوين والملصقات ومعاينات الحلقات التفاعلية تمثل محتوى نموذجياً لأغراض العرض.',
    hero: {
      kicker: 'مدينة الكويت · شبكة توزيع وبث الدراما القصيرة',
      featuredLabel: 'عمل درامي مميز (نموذج توضيحي)',
      watchFirstEpisode: 'شاهد الحلقة 01',
      viewSeriesDetails: 'ملف المسلسل',
      exploreCatalog: 'تصفح الكتالوج',
      partnerWithUs: 'الترخيص والتوزيع',
    },
    home: {
      featuredSectionTitle: 'أعمال درامية قصيرة مميزة',
      featuredSectionSubtitle:
        'سرد درامي متسلسل عالي الجاذبية، مصمم للمشاهدة العمودية عبر الهواتف والعرض السينمائي الواسع.',
      latestSectionTitle: 'أحدث الإصدارات التوضيحية',
      latestSectionSubtitle:
        'عناوين نموذجية مضافة حديثاً تبرز إيقاع الحلقات المكثفة والترجمة المزدوجة باللغتين العربية والإنجليزية.',
      categoriesSectionTitle: 'تصنيفات الدراما المختارة',
      categoriesSectionSubtitle:
        'اختر التصنيف الدرامي لتصفية كتالوج العرض التوضيحي في دراما بلس.',
      b2bCalloutTitle: 'وزّع كتالوج أعمالك الدرامية القصيرة مع دراما بلس',
      b2bCalloutBody:
        'نعقد شراكات مباشرة مع شركات الإنتاج وأصحاب حقوق المحتوى المعتمدين في الخليج والشرق الأوسط والأسواق الدولية عبر اتفاقيات ترخيص حصري أو عقود غير حصرية لتقاسم الإيرادات.',
      b2bCalloutAction: 'استعرض نماذج الشراكة',
      viewAllCatalog: 'عرض الكتالوج الكامل',
    },
    discover: {
      title: 'استكشف الدراما القصيرة',
      subtitle:
        'ابحث وصفِّ كتالوج التوزيع النموذجي في دراما بلس حسب التصنيف أو نموذج الترخيص أو الكلمات المفتاحية.',
      searchPlaceholder: 'ابحث بالعنوان، المخرج، الموضوع، أو طاقم التمثيل...',
      genreFilterLabel: 'التصنيف',
      licensingFilterLabel: 'نموذج التوزيع',
      allLicensing: 'جميع الاتفاقيات',
      exclusiveLicensing: 'ترخيص حصري',
      revenueShareLicensing: 'تقاسم الإيرادات',
      resultsCount: (count: number) => `عرض ${count} من المسلسلات النموذجية`,
      resetFilters: 'إعادة ضبط الفلاتر',
      noResultsTitle: 'لم يتم العثور على أعمال مطابقة',
      noResultsBody:
        'يرجى تعديل كلمات البحث أو إعادة ضبط فلاتر التصنيف والترخيص لعرض كافة العناوين النموذجية.',
    },
    details: {
      backToCatalog: 'العودة إلى الكتالوج',
      watchNow: 'ابدأ الحلقة 01',
      synopsisTitle: 'ملخص المسلسل',
      episodesTitle: 'دليل الحلقات والمعاينات التفاعلية',
      productionSpecsTitle: 'ملف الإنتاج والتوزيع',
      originLabel: 'بلد المنشأ',
      studioLabel: 'شريك الإنتاج',
      directorLabel: 'المخرج',
      castLabel: 'البطولة',
      licensingModelLabel: 'اتفاقية التوزيع',
      audioSubtitlesLabel: 'الصوت والترجمة',
      formatLabel: 'صيغ العرض',
      episodePrefix: 'الحلقة',
      playEpisode: 'مشاهدة المعاينة',
      demoCatalogNotice:
        'إدخال نموذجي توضيحي · البيانات والمعاينة التفاعلية مقدمة لأغراض تقييم المنصة.',
    },
    watch: {
      backToSeries: 'العودة لملف المسلسل',
      demoPlayerNotice:
        'محرك المعاينة السينمائي التفاعلي · عرض توضيحي للكتالوج (بدون روابط فيديو خارجية)',
      episodeListTitle: 'حلقات المسلسل',
      nowPlaying: 'يُعرض الآن',
      sceneLocationLabel: 'موقع المشهد',
      aspectModeCinema: '16:9 سينمائي',
      aspectModeVertical: '9:16 عمودي',
      subtitlesLangLabel: 'الترجمة',
      subtitlesBoth: 'عربي + EN',
      subtitlesAr: 'العربية',
      subtitlesEn: 'English',
      subtitlesOff: 'إيقاف',
      speedLabel: 'السرعة',
      prevEpisode: 'الحلقة السابقة',
      nextEpisode: 'الحلقة التالية',
      synopsisHeading: 'ملخص الحلقة',
      licensingInquiries: 'استفسر عن حقوق الترخيص الإقليمي',
    },
    partnerships: {
      kicker: 'الاستحواذ وتوزيع المحتوى · مدينة الكويت',
      title: 'شراكات الترخيص وتقاسم الإيرادات',
      subtitle:
        'تتعاون دراما بلس مع استوديوهات الإنتاج، المنتجين المستقلين، وأصحاب الحقوق لتوزيع واستثمار المسلسلات الدرامية القصيرة إقليمياً وعالمياً.',
      modelsTitle: 'أطر التوزيع التجاري',
      model1Title: '01. الترخيص الإقليمي الحصري',
      model1Body:
        'حقوق توزيع رقمي حصرية لفترة محددة في منطقة الشرق الأوسط وشمال أفريقيا أو عالمياً، مع عوائد ترخيص واضحة وتوطين تسويقي ثنائي اللغة.',
      model1Meta: 'عقود 12–36 شهراً · تعريب وترجمة كاملة · أولوية العرض الرئيسي',
      model2Title: '02. تقاسم الإيرادات غير الحصري',
      model2Body:
        'احتفظ بملكية الحقوق الأساسية مع توسيع نطاق الجمهور. تقارير ربع سنوية شفافة تستند إلى معدلات إكمال الحلقات والمشاهدة الفعلية.',
      model2Meta: 'نوافذ عرض غير حصرية · كشوف تسوية ربع سنوية · تقارير أداء مباشرة',
      model3Title: '03. التطوير المشترك وتوطين الصيغ',
      model3Body:
        'خدمات ما بعد الإنتاج، الترجمة والدبلجة باللهجات العربية، وإعادة التأطير العمودي 9:16 لكتالوجات الدراما القصيرة الدولية الداخلة إلى أسواق الخليج.',
      model3Meta: 'مواءمة ثقافية خليجية · نسخ عرض مزدوجة · توثيق سلسلة الحقوق',
      workflowTitle: 'مسار الاستحواذ واعتماد الأعمال',
      step1Title: '01. التحقق من الحقوق وسلسلة الملكية',
      step1Body:
        'تقديم ملخص العمل، عدد الحلقات، النطاق الجغرافي المتاح، ووثائق ملكية الحقوق إلى مكتب التراخيص في مدينة الكويت.',
      step2Title: '02. الفحص الفني والماستر ثنائي اللغة',
      step2Body:
        'يراجع فريقنا الفني مستويات المزج الصوتي، مزامنة الترجمة (العربية والإنجليزية)، وتوافق أبعاد العرض.',
      step3Title: '03. توقيع الاتفاقية والإطلاق على المنصة',
      step3Body:
        'عقب إبرام العقد، يُجدول العمل للإطلاق ضمن باقاتنا المختارة مع حماية كاملة للحقوق وتقارير أداء دورية.',
      specsTitle: 'المعايير الفنية والتحريرية للتسليم',
      specFormat: 'أبعاد العرض: عمودي أصلي 9:16 (1080×1920) أو ماستر سينمائي 16:9 (3840×2160)',
      specEpisodeLength: 'مدة الحلقة: من 90 إلى 180 ثانية لكل حلقة قصيرة',
      specSeriesArc: 'هيكل الموسم: من 5 إلى 60 حلقة متسلسلة لكل قوس درامي مكتمل',
      specRights: 'الوثائق: يشترط تقديم إثبات ملكية حقوق التوزيع وبيانات حقوق الموسيقى',
      ctaTitle: 'قدّم كتالوج أعمالك لمراجعة الاستحواذ',
      ctaBody:
        'تواصل مباشرة مع مكتب التراخيص والاستحواذ عبر البريد licensing@dramaplusapp.com أو أرسل ملف الشراكة أدناه.',
      ctaButton: 'تواصل مع مكتب التراخيص',
    },
    about: {
      kicker: 'الملف المؤسسي · dramaplusapp.com',
      title: 'عن دراما بلس',
      subtitle:
        'تتخذ دراما بلس من مدينة الكويت مقراً لها، وهي منصة رقمية متخصصة في توزيع وبث الدراما القصيرة المسلسلة ذات القيمة الإنتاجية السينمائية.',
      missionTitle: 'لماذا الدراما القصيرة المسلسلة',
      missionBody:
        'يتطلع الجمهور المعاصر إلى سرد سينمائي رفيع المستوى يناسب إيقاع الحياة اليومية. تجمع دراما بلس بين القيمة الإنتاجية العالية—من إضاءة متقنة وأداء تمثيلي قوي ونصوص محكمة—وبين حلقات مكثفة مدتها دقيقتان إلى ثلاث دقائق مصممة للهواتف ومختلف الشاشات.',
      kuwaitHubTitle: 'انطلاقاً من مدينة الكويت إلى الشرق الأوسط والعالم',
      kuwaitHubBody:
        'من قلب مدينة الكويت، الرائدة تاريخياً في صناعة الدراما الخليجية والإنتاج التلفزيوني، تدعم دراما بلس السرد الدرامي الإقليمي وتعقد شراكات مع أصحاب الحقوق الدوليين لتقديم أعمال متميزة لجمهور اللغتين العربية والإنجليزية.',
      standardsTitle: 'ركائز المنصة',
      standard1Title: '01. حقوق موثقة واحترام للمنتجين',
      standard1Body:
        'يخضع كل عمل يُوزع عبر دراما بلس لاتفاقيات ترخيص تعاقدية واضحة أو عقود تقاسم إيرادات مع أصحاب الحقوق المعتمدين.',
      standard2Title: '02. تجربة ثنائية اللغة أصيلة',
      standard2Body:
        'مصممة بالكامل لدعم التصفح السلس باللغتين العربية (RTL) والإنجليزية (LTR) مع ترجمة احترافية وتصنيف تحريري دقيق.',
      standard3Title: '03. جودة سينمائية مصممة للهاتف أولاً',
      standard3Body:
        'بنية عرض متطورة توازن بين راحة المشاهدة العمودية عبر الهاتف والتكوين البصري السينمائي الواسع.',
      corporateFactsTitle: 'الدليل المؤسسي',
      hqLabel: 'المقر الرئيسي',
      hqValue: 'مدينة الكويت، دولة الكويت',
      domainLabel: 'النطاق الرسمي',
      domainValue: 'dramaplusapp.com',
      licensingDeskLabel: 'مكتب التراخيص والاستحواذ',
      businessModelLabel: 'نموذج الأعمال',
      businessModelValue: 'ترخيص المحتوى وتوزيع الدراما القصيرة بنظام تقاسم الإيرادات',
    },
    contact: {
      kicker: 'الاستحواذ والاتصال المؤسسي',
      title: 'تواصل مع دراما بلس',
      subtitle:
        'لمقترحات ترخيص المحتوى، شراكات الإنتاج، استفسارات التوزيع، أو التواصل الإعلامي، يسعدنا تواصلكم مع فريقنا في مدينة الكويت.',
      directDeskTitle: 'مكتب التراخيص والتواصل المباشر',
      emailLabel: 'البريد الرسمي للتراخيص',
      hqAddressLabel: 'موقع المقر الرئيسي',
      hqAddressValue: 'مدينة الكويت، دولة الكويت',
      businessHoursLabel: 'ساعات العمل الرسمية',
      businessHoursValue: 'الأحد – الخميس · 09:00 – 17:00 (توقيت الكويت GMT+3)',
      formTitle: 'إرسال طلب ترخيص أو شراكة توزيع',
      nameLabel: 'الاسم الكامل',
      namePlaceholder: 'أدخل اسمك الكامل',
      organizationLabel: 'شركة الإنتاج / المؤسسة',
      organizationPlaceholder: 'اسم الاستوديو أو الجهة المالكة للحقوق',
      emailInputLabel: 'البريد الإلكتروني الرسمي',
      emailPlaceholder: 'name@company.com',
      inquiryTypeLabel: 'إطار الشراكة المطلوب',
      inquiryTypes: {
        exclusive: 'ترخيص محتوى حصري',
        revenue_share: 'شراكة تقاسم إيرادات غير حصرية',
        coproduction: 'إنتاج مشترك وتوطين أعمال',
        general: 'استفسار مؤسسي عام',
      },
      catalogLinkLabel: 'مرجع الكتالوج أو ملف العمل (اختياري)',
      catalogLinkPlaceholder: 'رابط ملف الأعمال أو اسم المسلسل المرجعي',
      messageLabel: 'ملخص المشروع والنطاق الجغرافي للحقوق',
      messagePlaceholder:
        'يرجى توضيح صيغة المسلسل، عدد الحلقات، الأقاليم المتاحة للترخيص، ونموذج الشراكة المفضل...',
      submitButton: 'تجهيز وإرسال الطلب',
      successTitle: 'تم تسجيل ملف الاستفسار بنجاح',
      successBody:
        'تم تنظيم طلب الشراكة الخاص بكم لمكتب الاستحواذ. كما يمكنكم إرسال ملف الكتالوج الرسمي مباشرة إلى licensing@dramaplusapp.com.',
      sendAnother: 'إرسال استفسار آخر',
    },
    legal: {
      kicker: 'الحوكمة والامتثال القانوني · dramaplusapp.com',
      title: 'سياسة الخصوصية وشروط الاستخدام',
      subtitle:
        'المعايير التنظيمية، حقوق الملكية الفكرية، وضوابط خصوصية البيانات التي تحكم منصة دراما بلس للتوزيع الرقمي.',
      privacyTab: 'سياسة الخصوصية',
      termsTab: 'شروط الاستخدام وإشعار التراخيص',
      lastUpdated: 'تاريخ السريان: ديسمبر 2026 · الاختصاص القضائي: دولة الكويت',
    },
    footer: {
      tagline:
        'منصة رقمية لتوزيع وبث الدراما القصيرة، تعقد شراكات مع شركات الإنتاج وأصحاب حقوق المحتوى عبر اتفاقيات الترخيص وتقاسم الإيرادات.',
      headquarters: 'المقر الرئيسي: مدينة الكويت، الكويت',
      navigation: 'أقسام المنصة',
      legalAndPolicy: 'الحوكمة والشؤون القانونية',
      privacyPolicy: 'سياسة الخصوصية',
      termsOfService: 'شروط الاستخدام',
      licensingContact: 'مكتب التراخيص',
      copyright: '© 2026 دراما بلس (dramaplusapp.com). جميع الحقوق محفوظة.',
      demoDisclaimer:
        'بيئة عرض توضيحية: كافة الأعمال والمعاينات التفاعلية المدرجة تمثل محتوى نموذجياً لأغراض استعراض المنصة.',
    },
  },
};
