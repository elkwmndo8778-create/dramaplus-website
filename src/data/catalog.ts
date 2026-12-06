import { DramaSeries, GenreKey } from '../types/drama';

export const HERO_BACKDROP_URL =
  '/src/assets/images/hero_featured_backdrop_1796500906136.jpg';

export const GENRE_CATEGORIES: {
  key: GenreKey;
  label: { en: string; ar: string };
  description: { en: string; ar: string };
}[] = [
  {
    key: 'all',
    label: { en: 'All Categories', ar: 'جميع التصنيفات' },
    description: {
      en: 'Complete demonstration catalog across all serialized short-drama formats.',
      ar: 'كتالوج العرض التجريبي الكامل عبر جميع صيغ الدراما القصيرة المسلسلة.',
    },
  },
  {
    key: 'family_dynasty',
    label: { en: 'Family Dynasty', ar: 'صراعات العائلات' },
    description: {
      en: 'Succession battles, generational secrets, and high-stakes inheritance disputes.',
      ar: 'معارك الخلافة، أسرار الأجيال، ونزاعات الميراث عالية المخاطر.',
    },
  },
  {
    key: 'corporate_noir',
    label: { en: 'Corporate Noir', ar: 'تشويق الشركات' },
    description: {
      en: 'Boardroom betrayals, sovereign wealth intrigue, and financial espionage.',
      ar: 'خيانات مجالس الإدارة، كواليس الثروات، والتجسس المالي.',
    },
  },
  {
    key: 'thriller',
    label: { en: 'Urban Thriller', ar: 'إثارة وتشويق' },
    description: {
      en: 'Fast-paced midnight pursuits, disappearance mysteries, and tactical suspense.',
      ar: 'مطاردات منتصف الليل السريعة، ألغاز الاختفاء، والتشويق التكتيكي.',
    },
  },
  {
    key: 'heritage_drama',
    label: { en: 'Heritage & Society', ar: 'دراما اجتماعية وتراثية' },
    description: {
      en: 'Intimate gulf courtyard dramas bridging tradition, honor, and modern ambition.',
      ar: 'دراما اجتماعية خليجية تجمع بين الأصالة والشرف والطموح المعاصر.',
    },
  },
  {
    key: 'legal_mystery',
    label: { en: 'Legal Mystery', ar: 'غموض قانوني' },
    description: {
      en: 'Sealed affidavits, cold-case arbitrations, and ethical reckonings.',
      ar: 'ملفات مختومة، قضايا تحكيم غامضة، ومواجهات أخلاقية حاسمة.',
    },
  },
];

function buildEpisodes(
  seriesId: string,
  episodeData: {
    titleEn: string;
    titleAr: string;
    synopsisEn: string;
    synopsisAr: string;
    durationSeconds: number;
    locationEn: string;
    locationAr: string;
    mood: 'crimson' | 'amber' | 'obsidian' | 'burgundy';
    cues: {
      speakerEn: string;
      speakerAr: string;
      textEn: string;
      textAr: string;
    }[];
  }[]
) {
  return episodeData.map((ep, idx) => {
    const mins = Math.floor(ep.durationSeconds / 60);
    const secs = ep.durationSeconds % 60;
    const formatted = `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
    const slice = Math.floor(ep.durationSeconds / ep.cues.length);

    return {
      id: `${seriesId}-ep-${idx + 1}`,
      number: idx + 1,
      title: { en: ep.titleEn, ar: ep.titleAr },
      synopsis: { en: ep.synopsisEn, ar: ep.synopsisAr },
      durationSeconds: ep.durationSeconds,
      durationFormatted: formatted,
      sceneLocation: { en: ep.locationEn, ar: ep.locationAr },
      lightingMood: ep.mood,
      subtitles: ep.cues.map((c, cIdx) => ({
        startTime: cIdx * slice,
        endTime: (cIdx + 1) * slice,
        speaker: { en: c.speakerEn, ar: c.speakerAr },
        text: { en: c.textEn, ar: c.textAr },
      })),
    };
  });
}

export const SAMPLE_CATALOG: DramaSeries[] = [
  {
    id: 'velvet-covenant',
    slug: 'the-velvet-covenant',
    title: {
      en: 'The Velvet Covenant',
      ar: 'ميثاق المخمل',
    },
    tagline: {
      en: 'Every signature in the family ledger carries a price paid in silence.',
      ar: 'كل توقيع في سجل العائلة يحمل ثمناً يُدفع بالصمت.',
    },
    synopsis: {
      en: 'Following the sudden disappearance of a prominent shipping patriarch in Kuwait City, eldest daughter Layla Al-Mansoor uncovers a parallel trust agreement hidden inside the family foundation gallery. Across six tightly paced two-minute episodes, alliances fracture as board members and siblings confront the truth behind the foundation’s origins.',
      ar: 'عقب الاختفاء المفاجئ لعميد عائلة ملاحية بارزة في مدينة الكويت، تكتشف الابنة الكبرى ليلى المنصور اتفاقية ائتمان موازية مخبأة داخل رواق مؤسسة العائلة. عبر ست حلقات مكثفة مدة كل منها دقيقتان، تتصدع التحالفات حين يواجه أعضاء المجلس والأشقاء الحقيقة الكامنة وراء تأسيس المجموعة.',
    },
    posterUrl: '/src/assets/images/poster_velvet_covenant_1796500908922.jpg',
    backdropUrl: HERO_BACKDROP_URL,
    releaseYear: 2026,
    genreKey: 'family_dynasty',
    genreLabel: { en: 'Family Dynasty', ar: 'صراعات العائلات' },
    licensingKey: 'exclusive',
    licensingLabel: {
      en: 'Exclusive Distribution Example (Demo)',
      ar: 'نموذج توزيع حصري (مثال تجريبي)',
    },
    originLocation: { en: 'Kuwait City, Kuwait', ar: 'مدينة الكويت، الكويت' },
    productionStudio: {
      en: 'Dar Al-Noor Pictures (Fictional Demo Studio)',
      ar: 'دار النور للإنتاج الفني (استوديو افتراضي تجريبي)',
    },
    director: { en: 'Tariq Al-Sabah (Fictional)', ar: 'طارق الصباح (شخصية افتراضية)' },
    cast: [
      { en: 'Noor Al-Hussaini', ar: 'نور الحسيني' },
      { en: 'Faisal Al-Rashed', ar: 'فيصل الراشد' },
      { en: 'Dalal Al-Qattan', ar: 'دلال القطان' },
    ],
    audioLanguages: { en: 'Arabic (Gulf Dialect)', ar: 'العربية (لهجة خليجية)' },
    subtitleLanguages: { en: 'Arabic · English', ar: 'العربية · الإنجليزية' },
    maturityRating: '15+',
    totalEpisodes: 6,
    avgEpisodeDuration: { en: '2 min / ep', ar: '2 دقيقة / حلقة' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: true,
    isLatest: true,
    accentHex: '#C81E32',
    episodes: buildEpisodes('velvet-covenant', [
      {
        titleEn: 'The Empty Chair at Twilight',
        titleAr: 'المقعد الخالي عند الغسق',
        synopsisEn:
          'An emergency board session begins at dusk atop the Al-Mansoor tower while the chairman’s seat remains unoccupied.',
        synopsisAr:
          'تبدأ جلسة طارئة لمجلس الإدارة عند الغسق في قمة برج المنصور بينما يظل مقعد الرئيس شاغراً.',
        durationSeconds: 120,
        locationEn: 'Al-Mansoor Tower Penthouse, Kuwait City',
        locationAr: 'بنتهاوس برج المنصور، مدينة الكويت',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'Forty-eight hours without a single transmission from the port authority.',
            textAr: 'ثمانٍ وأربعون ساعة دون إشارة واحدة من هيئة الميناء.',
          },
          {
            speakerEn: 'Faisal',
            speakerAr: 'فيصل',
            textEn: 'The market opens at nine. If the chair is empty, the shares will freefall.',
            textAr: 'السوق يفتح في التاسعة. إن بقي المقعد خالياً فستهوي الأسهم.',
          },
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'Wait until you read the addendum sealed inside his gallery vault.',
            textAr: 'انتظر حتى تقرأ الملحق المختوم داخل خزنة الرواق الخاصة به.',
          },
          {
            speakerEn: 'Faisal',
            speakerAr: 'فيصل',
            textEn: 'There was no second codicil registered with the ministry.',
            textAr: 'لم يكن هناك أي ملحق ثانٍ مسجل لدى الوزارة.',
          },
        ],
      },
      {
        titleEn: 'Key to the Marble Corridor',
        titleAr: 'مفتاح الممر الرخامي',
        synopsisEn:
          'Layla enters the private art wing after midnight and discovers a ledger dating back to the 1998 maritime merger.',
        synopsisAr:
          'تدخل ليلى جناح الفنون الخاص بعد منتصف الليل وتكتشف سجلاً يعود إلى الاندماج البحري عام 1998.',
        durationSeconds: 125,
        locationEn: 'Foundation Marble Gallery',
        locationAr: 'رواق المؤسسة الرخامي',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Archivist',
            speakerAr: 'أمين الأرشيف',
            textEn: 'Only two biometrics were authorized to unlock this archive.',
            textAr: 'بصمتان فقط كانتا مخولتين لفتح هذا الأرشيف.',
          },
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'My father added my signature three days before his vessel departed.',
            textAr: 'أضاف والدي توقيعي قبل ثلاثة أيام من إبحار سفينته.',
          },
          {
            speakerEn: 'Archivist',
            speakerAr: 'أمين الأرشيف',
            textEn: 'Look at page fourteen. The beneficiary is not a family member.',
            textAr: 'انظري إلى الصفحة الرابعة عشرة. المستفيد ليس فرداً من العائلة.',
          },
        ],
      },
      {
        titleEn: 'The Third Beneficiary',
        titleAr: 'المستفيد الثالث',
        synopsisEn:
          'A mysterious holding entity demands voting control over the fleet during the morning arbitration hearing.',
        synopsisAr:
          'شركة قابضة غامضة تطالب بحق التصويت الحاسم على الأسطول البحري خلال جلسة التحكيم الصباحية.',
        durationSeconds: 118,
        locationEn: 'Executive Legal Chambers',
        locationAr: 'مكتب الشؤون القانونية التنفيذية',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Counsel Nasser',
            speakerAr: 'المستشار ناصر',
            textEn: 'The transfer clause activates automatically if the chairman is absent for 72 hours.',
            textAr: 'يتفعل بند نقل الملكية تلقائياً إذا غاب الرئيس لمدة 72 ساعة.',
          },
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'Then someone on our own board knew the exact hour he would vanish.',
            textAr: 'إذن هناك شخص في مجلس إدارتنا كان يعلم الساعة الدقيقة لاختفائه.',
          },
        ],
      },
      {
        titleEn: 'Red Ink on Obsidian',
        titleAr: 'حبر أحمر على الرخام الأسود',
        synopsisEn:
          'Faisal confronts his private banker when wire transfers trace back to his own division.',
        synopsisAr:
          'يواجه فيصل مصرفيه الخاص عندما تقود التحويلات المالية إلى قسمه مباشرة.',
        durationSeconds: 124,
        locationEn: 'Corniche Private Lounge',
        locationAr: 'الردهة الخاصة على الواجهة البحرية',
        mood: 'obsidian',
        cues: [
          {
            speakerEn: 'Faisal',
            speakerAr: 'فيصل',
            textEn: 'Who authorized the collateral pledge using my credentials?',
            textAr: 'من الذي صرح برهن الضمانات باستخدام بيانات اعتمادي؟',
          },
          {
            speakerEn: 'Banker',
            speakerAr: 'المصرفي',
            textEn: 'The order came from inside your residence at 2:14 AM.',
            textAr: 'صدر الأمر من داخل مقر إقامتك في الساعة 2:14 فجراً.',
          },
        ],
      },
      {
        titleEn: 'Witness at Shuwaikh Port',
        titleAr: 'شاهد في ميناء الشويخ',
        synopsisEn:
          'A harbor master delivers a transponder log that changes everything Layla believed.',
        synopsisAr:
          'يسلم مراقب الميناء سجل إرسال يغير كل ما كانت ليلى تعتقده.',
        durationSeconds: 122,
        locationEn: 'Shuwaikh Container Terminal',
        locationAr: 'محطة حاويات الشويخ',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Harbor Master',
            speakerAr: 'مراقب الميناء',
            textEn: 'The yacht never crossed international waters. It docked at berth seven.',
            textAr: 'اليخت لم يعبر المياه الدولية قط. لقد رسا في الرصيف السابع.',
          },
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'He never left Kuwait City. He is watching how we divide the empire.',
            textAr: 'لم يغادر مدينة الكويت أبداً. إنه يراقب كيف نقتسم الإمبراطورية.',
          },
        ],
      },
      {
        titleEn: 'The Covenant Revealed',
        titleAr: 'انكشاف الميثاق',
        synopsisEn:
          'In the sixth and final episode, the boardroom doors lock as the true architect of the test steps forward.',
        synopsisAr:
          'في الحلقة السادسة والأخيرة، تُغلق أبواب قاعة المجلس مع تقدم المهندس الحقيقي للاختبار.',
        durationSeconds: 130,
        locationEn: 'Al-Mansoor Sovereign Boardroom',
        locationAr: 'قاعة مجلس المنصور الكبرى',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Layla Al-Mansoor',
            speakerAr: 'ليلى المنصور',
            textEn: 'A dynasty does not fall from outside pressure—only from internal greed.',
            textAr: 'السلالات العريقة لا تسقط بضغط من الخارج، بل بالجشع من الداخل.',
          },
          {
            speakerEn: 'Chairman Al-Mansoor',
            speakerAr: 'الرئيس المنصور',
            textEn: 'And only one of you chose to protect the name over the equity.',
            textAr: 'وواحد منكم فقط اختار حماية الاسم بدلاً من الحصص المالية.',
          },
        ],
      },
    ]),
  },
  {
    id: 'crimson-mirage',
    slug: 'crimson-mirage',
    title: {
      en: 'Crimson Mirage',
      ar: 'سراب قرمزي',
    },
    tagline: {
      en: 'Out in the desert glass reserve, fortunes evaporate before sunrise.',
      ar: 'في محمية الزجاج الصحراوية، تتبخر الثروات قبل شروق الشمس.',
    },
    synopsis: {
      en: 'An architectural developer hosts a private investor retreat at an isolated desert glass sanctuary outside Kuwait City. Across five two-minute episodes, when a high-stakes acquisition contract is sabotaged during a blackout, six guests realize none of them were invited by coincidence.',
      ar: 'يستضيف مطور معماري ملتقى استثمارياً خاصاً في ملاذ زجاجي منعزل في الصحراء خارج مدينة الكويت. عبر خمس حلقات مدة كل منها دقيقتان، وعندما يتم تعطيل عقد استحواذ ضخم أثناء انقطاع التيار، يدرك ستة ضيوف أن أياً منهم لم يُدعَ بمحض الصدفة.',
    },
    posterUrl: '/src/assets/images/poster_crimson_mirage_1796500910631.jpg',
    backdropUrl: '/src/assets/images/poster_crimson_mirage_1796500910631.jpg',
    releaseYear: 2026,
    genreKey: 'corporate_noir',
    genreLabel: { en: 'Corporate Noir', ar: 'تشويق الشركات' },
    licensingKey: 'revenue_share',
    licensingLabel: {
      en: 'Revenue-Share Example (Demo)',
      ar: 'نموذج تقاسم الإيرادات (مثال تجريبي)',
    },
    originLocation: { en: 'Kuwait & UAE Co-Production', ar: 'إنتاج مشترك كويتي إماراتي' },
    productionStudio: {
      en: 'Mirage Frame Studios (Fictional Demo Studio)',
      ar: 'استوديوهات سراب فريم (استوديو افتراضي تجريبي)',
    },
    director: { en: 'Yousef Al-Mutairi (Fictional)', ar: 'يوسف المطيري (شخصية افتراضية)' },
    cast: [
      { en: 'Bader Al-Kandari', ar: 'بدر الكندري' },
      { en: 'Reem Al-Ali', ar: 'ريم العلي' },
    ],
    audioLanguages: { en: 'Arabic', ar: 'العربية' },
    subtitleLanguages: { en: 'Arabic · English', ar: 'العربية · الإنجليزية' },
    maturityRating: '15+',
    totalEpisodes: 5,
    avgEpisodeDuration: { en: '2 min / ep', ar: '2 دقيقة / حلقة' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: true,
    isLatest: true,
    accentHex: '#D97706',
    episodes: buildEpisodes('crimson-mirage', [
      {
        titleEn: 'Invitation in Amber',
        titleAr: 'دعوة بلون الكهرمان',
        synopsisEn:
          'Six investors arrive at the desert glass sanctuary amidst a complete communications blackout.',
        synopsisAr:
          'يصل ستة مستثمرين إلى الملاذ الزجاجي الصحراوي وسط انقطاع تام لشبكة الاتصالات.',
        durationSeconds: 120,
        locationEn: 'Al-Nafud Glass Villa',
        locationAr: 'فيلا الزجاج الصحراوية',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Bader',
            speakerAr: 'بدر',
            textEn: 'Welcome to the sanctuary. For the next six hours, the outside market does not exist.',
            textAr: 'مرحباً بكم في الملاذ. خلال الساعات الست القادمة، السوق الخارجي غير موجود.',
          },
          {
            speakerEn: 'Reem',
            speakerAr: 'ريم',
            textEn: 'Why are the security shutters sealed from the outside?',
            textAr: 'لماذا أُغلقت البوابات الأمنية من الخارج؟',
          },
        ],
      },
      {
        titleEn: 'Reflections in the Dark Pool',
        titleAr: 'انعكاسات في المسبح المظلم',
        synopsisEn:
          'A missing encrypted drive surfaces beside the infinity pool as tensions escalate among the attendees.',
        synopsisAr:
          'يظهر قرص مشفر مفقود بجانب المسبح مع تصاعد التوتر بين الحاضرين.',
        durationSeconds: 122,
        locationEn: 'Sanctuary Terrace',
        locationAr: 'شرفة الملاذ الخارجية',
        mood: 'obsidian',
        cues: [
          {
            speakerEn: 'Bader',
            speakerAr: 'بدر',
            textEn: 'Someone copied the sovereign tender before the lights went down.',
            textAr: 'أحدهم نسخ ملف المناقصة قبل انطفاء الأنوار.',
          },
          {
            speakerEn: 'Reem',
            speakerAr: 'ريم',
            textEn: 'Or you staged the blackout to force our signatures.',
            textAr: 'أو أنك دبّرت انقطاع الكهرباء لإجبارنا على التوقيع.',
          },
        ],
      },
      {
        titleEn: 'The Silent Auction',
        titleAr: 'المزاد الصامت',
        synopsisEn:
          'Each guest receives an envelope detailing their hidden financial liabilities.',
        synopsisAr:
          'يتلقى كل ضيف مظروفاً يفصّل التزاماته المالية المخفية.',
        durationSeconds: 118,
        locationEn: 'Glass Pavilion Dining Hall',
        locationAr: 'قاعة الجناح الزجاجي',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Bader',
            speakerAr: 'بدر',
            textEn: 'Transparency is expensive, isn’t it?',
            textAr: 'الشفافية مكلفة للغاية، أليس كذلك؟',
          },
        ],
      },
      {
        titleEn: 'Fault Lines in Glass',
        titleAr: 'تصدعات في الزجاج',
        synopsisEn:
          'An unexpected seventh arrival lands on the helipad shortly before dawn.',
        synopsisAr:
          'وصول ضيف سابع غير متوقع إلى مهبط الطائرات قبيل الفجر.',
        durationSeconds: 124,
        locationEn: 'Desert Helipad Ridge',
        locationAr: 'مهبط الملاذ الصحراوي',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Reem',
            speakerAr: 'ريم',
            textEn: 'That helicopter belongs to the regulatory commission.',
            textAr: 'تلك المروحية تابعة لهيئة الرقابة المالية.',
          },
        ],
      },
      {
        titleEn: 'First Light Over the Dunes',
        titleAr: 'أول ضوء فوق الكثبان',
        synopsisEn:
          'As dawn breaks in the fifth episode, only one party walks away with the development charter.',
        synopsisAr:
          'مع بزوغ الفجر في الحلقة الخامسة، يخرج طرف واحد فقط بوثيقة التطوير العقاري.',
        durationSeconds: 126,
        locationEn: 'Sanctuary Horizon Deck',
        locationAr: 'منصة الأفق الصحراوي',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Reem',
            speakerAr: 'ريم',
            textEn: 'A mirage only fools those who refuse to look at the ground beneath them.',
            textAr: 'السراب لا يخدع إلا من يرفض النظر إلى الأرض التي يقف عليها.',
          },
        ],
      },
    ]),
  },
  {
    id: 'echoes-of-silence',
    slug: 'echoes-of-silence',
    title: {
      en: 'Echoes of the Sealed Wax',
      ar: 'أصداء الختم الشمعي',
    },
    tagline: {
      en: 'A letter unopened for twenty years demands an answer tonight.',
      ar: 'رسالة لم تُفتح منذ عشرين عاماً تطالب بإجابة هذه الليلة.',
    },
    synopsis: {
      en: 'When a retiring arbitration judge discovers an unbroken burgundy wax seal inside his late mentor’s mahogany desk, he has until midnight across five two-minute episodes to decide whether to reopen a landmark commercial verdict that built three fortunes.',
      ar: 'عندما يكتشف قاضي تحكيم على وشك التقاعد ختماً شمعياً عنابياً لم يُفض داخل مكتب أستاذه الراحل، يصبح أمامه حتى منتصف الليل عبر خمس حلقات مدة كل منها دقيقتان ليقرر ما إذا كان سيعيد فتح حكم تجاري تاريخي بُنيت عليه ثلاث ثروات.',
    },
    posterUrl: '/src/assets/images/poster_echoes_of_silence_1796500910541.jpg',
    backdropUrl: '/src/assets/images/poster_echoes_of_silence_1796500910541.jpg',
    releaseYear: 2026,
    genreKey: 'legal_mystery',
    genreLabel: { en: 'Legal Mystery', ar: 'غموض قانوني' },
    licensingKey: 'exclusive',
    licensingLabel: {
      en: 'Exclusive Distribution Example (Demo)',
      ar: 'نموذج توزيع حصري (مثال تجريبي)',
    },
    originLocation: { en: 'Kuwait City, Kuwait', ar: 'مدينة الكويت، الكويت' },
    productionStudio: {
      en: 'Al-Bayan Narrative Lab (Fictional Demo Studio)',
      ar: 'مختبر البيان السردي (استوديو افتراضي تجريبي)',
    },
    director: { en: 'Khalid Al-Awadhi (Fictional)', ar: 'خالد العوضي (شخصية افتراضية)' },
    cast: [
      { en: 'Sulaiman Al-Nouri', ar: 'سليمان النوري' },
      { en: 'Huda Al-Salem', ar: 'هدى السالم' },
    ],
    audioLanguages: { en: 'Arabic', ar: 'العربية' },
    subtitleLanguages: { en: 'Arabic · English', ar: 'العربية · الإنجليزية' },
    maturityRating: '12+',
    totalEpisodes: 5,
    avgEpisodeDuration: { en: '2 min / ep', ar: '2 دقيقة / حلقة' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: true,
    isLatest: false,
    accentHex: '#B91C1C',
    episodes: buildEpisodes('echoes-of-silence', [
      {
        titleEn: 'The Mahogany Drawer',
        titleAr: 'الدرج الخشبي العتيق',
        synopsisEn:
          'At 9:00 PM, Judge Sulaiman finds the hidden compartment beneath the brass desk lamp.',
        synopsisAr:
          'في التاسعة مساءً، يعثر القاضي سليمان على المخبأ السري تحت المصباح النحاسي.',
        durationSeconds: 118,
        locationEn: 'Chambers Study, Kuwait City',
        locationAr: 'مكتب القاضي الخاص، مدينة الكويت',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Judge Sulaiman',
            speakerAr: 'القاضي سليمان',
            textEn: 'Case 409 was closed in 2006. Why did he keep the original deposition?',
            textAr: 'القضية 409 أُغلقت عام 2006. لماذا احتفظ بالإفادة الأصلية؟',
          },
          {
            speakerEn: 'Huda',
            speakerAr: 'هدى',
            textEn: 'Because the statute of limitations expires tonight at midnight.',
            textAr: 'لأن مدة التقادم القانوني تنتهي الليلة عند منتصف الليل.',
          },
        ],
      },
      {
        titleEn: 'The Pocket Watch Stops',
        titleAr: 'توقف ساعة الجيب',
        synopsisEn:
          'An engraving inside the brass pocket watch reveals a cipher key to the tribunal archive.',
        synopsisAr:
          'يكشف نقش داخل ساعة الجيب النحاسية مفتاح شيفرة لأرشيف المحكمة.',
        durationSeconds: 122,
        locationEn: 'Tribunal Record Vault',
        locationAr: 'خزنة سجلات التحكيم',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Huda',
            speakerAr: 'هدى',
            textEn: 'Three signatures were forged on the engineering inspection report.',
            textAr: 'ثلاثة توقيعات زُوّرت في تقرير الفحص الهندسي.',
          },
        ],
      },
      {
        titleEn: 'A Knock at 10:45',
        titleAr: 'طرق على الباب في 10:45',
        synopsisEn:
          'An unexpected visitor offers an honorary lifetime position in exchange for handing over the envelope.',
        synopsisAr:
          'زائر غير متوقع يعرض منصباً فخرياً مدى الحياة مقابل تسليم المظروف.',
        durationSeconds: 120,
        locationEn: 'Mahogany Library',
        locationAr: 'المكتبة الخشبية',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Judge Sulaiman',
            speakerAr: 'القاضي سليمان',
            textEn: 'You knew the wax seal was still intact before you walked through that door.',
            textAr: 'كنت تعلم أن الختم الشمعي لم يُكسر قبل أن تدخل من ذلك الباب.',
          },
        ],
      },
      {
        titleEn: 'The Dissenting Opinion',
        titleAr: 'الرأي القضائي المخالف',
        synopsisEn:
          'Sulaiman reads his mentor’s handwritten confession under the warm tungsten lamp.',
        synopsisAr:
          'يقرأ سليمان اعتراف أستاذه المكتوب بخط اليد تحت ضوء المصباح الدافئ.',
        durationSeconds: 124,
        locationEn: 'Chambers Study',
        locationAr: 'مكتب القاضي الخاص',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Judge Sulaiman',
            speakerAr: 'القاضي سليمان',
            textEn: 'Justice delayed by twenty years is still a debt that must be settled.',
            textAr: 'العدالة المؤجلة لعشرين عاماً تظل ديناً لا بد من سداده.',
          },
        ],
      },
      {
        titleEn: 'Before the Twelfth Stroke',
        titleAr: 'قبل الدقة الثانية عشرة',
        synopsisEn:
          'With eight minutes remaining, the electronic filing portal awaits the judge’s final keystroke.',
        synopsisAr:
          'مع تبقي ثماني دقائق، تنتظر بوابة الإيداع الإلكتروني الضغطة الأخيرة من القاضي.',
        durationSeconds: 126,
        locationEn: 'High Arbitration Registry',
        locationAr: 'سجل التحكيم العالي',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Huda',
            speakerAr: 'هدى',
            textEn: 'Filing confirmed at 23:59. The record is public.',
            textAr: 'تم تأكيد الإيداع في الساعة 23:59. السجل أصبح علنياً.',
          },
        ],
      },
    ]),
  },
  {
    id: 'ash-and-gold',
    slug: 'courtyard-of-ash-and-gold',
    title: {
      en: 'Courtyard of Crimson Silk',
      ar: 'فناء الحرير القرمزي',
    },
    tagline: {
      en: 'Behind the stone arches of the old quarter, tradition and ambition collide.',
      ar: 'خلف الأقواس الحجرية في الحي العتيق، تتصادم التقاليد مع الطموح.',
    },
    synopsis: {
      en: 'Set inside a restored heritage courtyard house where a celebrated perfumery dynasty prepares its centennial collection across five two-minute episodes, a young master perfumer discovers that the rarest oud reserve has been replaced—threatening the family’s official commission.',
      ar: 'داخل بيت تراثي مُرمم حيث تستعد عائلة عريقة في صناعة العطور لإطلاق مجموعتها المئوية عبر خمس حلقات مدة كل منها دقيقتان، تكتشف خبيرة عطور شابة أن أندر مخزون من العود قد استُبدل، مما يهدد التكليف الرسمي للعائلة.',
    },
    posterUrl: '/src/assets/images/poster_ash_and_gold_1796500912948.jpg',
    backdropUrl: '/src/assets/images/poster_ash_and_gold_1796500912948.jpg',
    releaseYear: 2026,
    genreKey: 'heritage_drama',
    genreLabel: { en: 'Heritage & Society', ar: 'دراما اجتماعية وتراثية' },
    licensingKey: 'revenue_share',
    licensingLabel: {
      en: 'Revenue-Share Example (Demo)',
      ar: 'نموذج تقاسم الإيرادات (مثال تجريبي)',
    },
    originLocation: { en: 'Kuwait City, Kuwait', ar: 'مدينة الكويت، الكويت' },
    productionStudio: {
      en: 'Sadu Heritage Media (Fictional Demo Studio)',
      ar: 'سدو للإعلام التراثي (استوديو افتراضي تجريبي)',
    },
    director: { en: 'Mariam Al-Ghanim (Fictional)', ar: 'مريم الغانم (شخصية افتراضية)' },
    cast: [
      { en: 'Lulwa Al-Bader', ar: 'لولوة البدر' },
      { en: 'Hamad Al-Enezi', ar: 'حمد العنزي' },
    ],
    audioLanguages: { en: 'Arabic (Gulf Dialect)', ar: 'العربية (لهجة خليجية)' },
    subtitleLanguages: { en: 'Arabic · English', ar: 'العربية · الإنجليزية' },
    maturityRating: '12+',
    totalEpisodes: 5,
    avgEpisodeDuration: { en: '2 min / ep', ar: '2 دقيقة / حلقة' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: false,
    isLatest: true,
    accentHex: '#EA580C',
    episodes: buildEpisodes('ash-and-gold', [
      {
        titleEn: 'Lanterns Before Dusk',
        titleAr: 'فوانيس قبل الغسق',
        synopsisEn:
          'As crimson silk drapes are hung across the courtyard arches, Lulwa inspects the centennial cellar.',
        synopsisAr:
          'مع تعليق الستائر الحريرية القرمزية عبر أقواس الفناء، تتفقد لولوة قبو المئوية.',
        durationSeconds: 118,
        locationEn: 'Al-Bader Heritage Courtyard',
        locationAr: 'فناء بيت البدر التراثي',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Lulwa',
            speakerAr: 'لولوة',
            textEn: 'This distillation lacks the amber warmth of the forty-year reserve.',
            textAr: 'هذا التقطير يفتقر إلى دفء الكهرمان في مخزون الأربعين عاماً.',
          },
          {
            speakerEn: 'Hamad',
            speakerAr: 'حمد',
            textEn: 'The exhibition opens tomorrow evening. Nobody can know the vault was breached.',
            textAr: 'المعرض يفتتح مساء الغد. لا يجب أن يعلم أحد باختراق الخزنة.',
          },
        ],
      },
      {
        titleEn: 'Scent of Betrayal',
        titleAr: 'عبير الخيانة',
        synopsisEn:
          'A rival merchant house in the souq offers a suspiciously identical blend.',
        synopsisAr:
          'تقدم دار تجارية منافسة في السوق مزيجاً مطابقاً على نحو يثير الريبة.',
        durationSeconds: 120,
        locationEn: 'Old Souq Perfumery Arcade',
        locationAr: 'ممر العطور في السوق القديم',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Lulwa',
            speakerAr: 'لولوة',
            textEn: 'A formula can be stolen on paper, but patience cannot be forged.',
            textAr: 'يمكن سرقة التركيبة على الورق، لكن الصبر لا يمكن تزويره.',
          },
        ],
      },
      {
        titleEn: 'The Grandmother’s Ledger',
        titleAr: 'دفتر الجدة',
        synopsisEn:
          'Hidden behind the courtyard fountain tiles lies the original 1926 blending proportions.',
        synopsisAr:
          'خلف بلاط نافورة الفناء تكمن نسب المزج الأصلية لعام 1926.',
        durationSeconds: 122,
        locationEn: 'Courtyard Water Basin',
        locationAr: 'حوض الفناء الداخلي',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Lulwa',
            speakerAr: 'لولوة',
            textEn: 'She never kept the true reserve in the cellar—it was aging in the upper tower.',
            textAr: 'لم تحتفظ بالمخزون الحقيقي في القبو قط، بل كان يعتّق في البرج العلوي.',
          },
        ],
      },
      {
        titleEn: 'Night of Hundred Lanterns',
        titleAr: 'ليلة المئة فانوس',
        synopsisEn:
          'Distinguished guests gather under the stone arches as both houses present their creations.',
        synopsisAr:
          'يجتمع الضيوف تحت الأقواس الحجرية بينما تقدم الداران إبداعاتهما.',
        durationSeconds: 124,
        locationEn: 'Grand Stone Courtyard',
        locationAr: 'الفناء الحجري الكبير',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Hamad',
            speakerAr: 'حمد',
            textEn: 'One drop on burning charcoal will reveal which house holds the true heritage.',
            textAr: 'قطرة واحدة على الجمر ستكشف أي دار تمتلك الإرث الحقيقي.',
          },
        ],
      },
      {
        titleEn: 'The Centennial Seal',
        titleAr: 'ختم المئوية',
        synopsisEn:
          'Truth prevails in the courtyard as Lulwa is named custodian of the house.',
        synopsisAr:
          'تنتصر الحقيقة في الفناء مع تسمية لولوة أمينةً على إرث الدار.',
        durationSeconds: 126,
        locationEn: 'Al-Bader Heritage Courtyard',
        locationAr: 'فناء بيت البدر التراثي',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Lulwa',
            speakerAr: 'لولوة',
            textEn: 'Heritage is not what we lock away—it is what we carry forward with integrity.',
            textAr: 'التراث ليس ما نوصد عليه الأبواب، بل ما نحمله إلى المستقبل بنزاهة.',
          },
        ],
      },
    ]),
  },
  {
    id: 'midnight-protocol',
    slug: 'midnight-protocol',
    title: {
      en: 'Midnight Protocol',
      ar: 'بروتوكول منتصف الليل',
    },
    tagline: {
      en: 'In the rain-slicked financial district, every red taillight is a countdown.',
      ar: 'في الحي المالي تحت المطر، كل ضوء أحمر هو عد تنازلي.',
    },
    synopsis: {
      en: 'A cybersecurity compliance officer intercepts an unauthorized liquidity transfer during a rare midnight downpour in the financial quarter. Across five two-minute episodes, pursued through rain-slicked streets, he has ninety minutes to reach the central clearing facility.',
      ar: 'يرصد مسؤول امتثال للأمن السيبراني تحويل سيولة غير مصرح به أثناء هطول أمطار نادر عند منتصف الليل في الحي المالي. عبر خمس حلقات مدة كل منها دقيقتان، وبينما يُطارد عبر الشوارع المبتلة، أمامه تسعون دقيقة للوصول إلى مركز المقاصة الرئيسي.',
    },
    posterUrl: '/src/assets/images/poster_midnight_protocol_1796500913028.jpg',
    backdropUrl: '/src/assets/images/poster_midnight_protocol_1796500913028.jpg',
    releaseYear: 2026,
    genreKey: 'thriller',
    genreLabel: { en: 'Urban Thriller', ar: 'إثارة وتشويق' },
    licensingKey: 'exclusive',
    licensingLabel: {
      en: 'Exclusive Distribution Example (Demo)',
      ar: 'نموذج توزيع حصري (مثال تجريبي)',
    },
    originLocation: { en: 'Kuwait City, Kuwait', ar: 'مدينة الكويت، الكويت' },
    productionStudio: {
      en: 'Obsidian Frame Kuwait (Fictional Demo Studio)',
      ar: 'أوبسيديان فريم الكويت (استوديو افتراضي تجريبي)',
    },
    director: { en: 'Mishari Al-Harbi (Fictional)', ar: 'مشاري الحربي (شخصية افتراضية)' },
    cast: [
      { en: 'Fahad Al-Dosari', ar: 'فهد الدوسري' },
      { en: 'Sara Al-Mansouri', ar: 'سارة المنصوري' },
    ],
    audioLanguages: { en: 'Arabic', ar: 'العربية' },
    subtitleLanguages: { en: 'Arabic · English', ar: 'العربية · الإنجليزية' },
    maturityRating: '15+',
    totalEpisodes: 5,
    avgEpisodeDuration: { en: '2 min / ep', ar: '2 دقيقة / حلقة' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: false,
    isLatest: true,
    accentHex: '#DC2626',
    episodes: buildEpisodes('midnight-protocol', [
      {
        titleEn: '00:01 — The Red Ledger',
        titleAr: '00:01 — السجل الأحمر',
        synopsisEn:
          'An automated alert triggers on Fahad’s terminal as the district power grid switches to backup power.',
        synopsisAr:
          'ينطلق تنبيه آلي على شاشة فهد مع تحول شبكة الحي إلى الطاقة الاحتياطية.',
        durationSeconds: 118,
        locationEn: 'Financial District Tower 4',
        locationAr: 'البرج الرابع — الحي المالي',
        mood: 'obsidian',
        cues: [
          {
            speakerEn: 'Fahad',
            speakerAr: 'فهد',
            textEn: 'The clearing batch is scheduled for 01:30. Someone masked the routing header.',
            textAr: 'دفعة المقاصة مجدولة في 01:30. أحدهم أخفى ترويسة التوجيه.',
          },
          {
            speakerEn: 'Sara (Comms)',
            speakerAr: 'سارة (عبر الاتصال)',
            textEn: 'Get out of the building now. Security elevators just went manual.',
            textAr: 'اخرج من المبنى فوراً. مصاعد الأمن تحولت للوضع اليدوي.',
          },
        ],
      },
      {
        titleEn: '00:24 — Asphalt Reflections',
        titleAr: '00:24 — انعكاسات الأسفلت',
        synopsisEn:
          'Fahad navigates the rain-swept avenue while an unmarked dark coupe mirrors his route.',
        synopsisAr:
          'يشق فهد طريقه عبر الجادة الممطرة بينما تتبعه سيارة داكنة.',
        durationSeconds: 120,
        locationEn: 'Al-Shuhada Boulevard',
        locationAr: 'جادة الشهداء',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Fahad',
            speakerAr: 'فهد',
            textEn: 'They aren’t trying to stop the car—they’re jamming the uplink.',
            textAr: 'إنهم لا يحاولون إيقاف السيارة، بل يشوشون على إشارة الإرسال.',
          },
        ],
      },
      {
        titleEn: '00:48 — The Cold Node',
        titleAr: '00:48 — العقدة الباردة',
        synopsisEn:
          'Sara meets Fahad at an offline fiber relay station beneath the coastal highway.',
        synopsisAr:
          'تلتقي سارة بفهد في محطة ألياف ضوئية غير متصلة بالشبكة تحت الطريق الساحلي.',
        durationSeconds: 120,
        locationEn: 'Coastal Relay Sub-Station',
        locationAr: 'محطة الربط الساحلية',
        mood: 'amber',
        cues: [
          {
            speakerEn: 'Sara',
            speakerAr: 'سارة',
            textEn: 'To halt the settlement, we need the physical hardware token from the vault.',
            textAr: 'لإيقاف التسوية، نحتاج إلى مفتاح التشفير المادي من الخزنة.',
          },
        ],
      },
      {
        titleEn: '01:12 — Glass and Rain',
        titleAr: '01:12 — زجاج ومطر',
        synopsisEn:
          'Inside the clearing house lobby, the architect of the breach stands waiting.',
        synopsisAr:
          'داخل بهو مركز المقاصة، يقف مهندس الاختراق في الانتظار.',
        durationSeconds: 122,
        locationEn: 'Central Clearing Lobby',
        locationAr: 'بهو مركز المقاصة الرئيسي',
        mood: 'burgundy',
        cues: [
          {
            speakerEn: 'Fahad',
            speakerAr: 'فهد',
            textEn: 'You designed the firewall yourself. That’s why the audit missed it.',
            textAr: 'أنت من صمم جدار الحماية بنفسك، ولهذا لم يكشفه التدقيق.',
          },
        ],
      },
      {
        titleEn: '01:29 — Override Confirmed',
        titleAr: '01:29 — تأكيد الإلغاء',
        synopsisEn:
          'With seconds left on the settlement clock, the hardware key locks into the main terminal.',
        synopsisAr:
          'مع تبقي ثوانٍ على ساعة التسوية، يستقر المفتاح المادي داخل المنصة الرئيسية.',
        durationSeconds: 120,
        locationEn: 'Core Server Bridge',
        locationAr: 'جسر الخوادم الرئيسي',
        mood: 'crimson',
        cues: [
          {
            speakerEn: 'Sara',
            speakerAr: 'سارة',
            textEn: 'Transfer rolled back. All reserve accounts remain intact.',
            textAr: 'تم استرجاع التحويل. جميع الحسابات الاحتياطية سليمة تماماً.',
          },
        ],
      },
    ]),
  },
];
