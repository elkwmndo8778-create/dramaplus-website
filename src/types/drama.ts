export type Language = 'en' | 'ar';

export type PageRoute =
  | 'home'
  | 'discover'
  | 'details'
  | 'watch'
  | 'partnerships'
  | 'about'
  | 'contact'
  | 'legal'
  | 'admin';

export type GenreKey =
  | 'all'
  | 'family_dynasty'
  | 'corporate_noir'
  | 'thriller'
  | 'heritage_drama'
  | 'legal_mystery';

export type LicensingModelKey = 'all' | 'exclusive' | 'revenue_share';

export interface BilingualText {
  en: string;
  ar: string;
}

export interface SubtitleCue {
  startTime: number; // seconds
  endTime: number; // seconds
  speaker: BilingualText;
  text: BilingualText;
}

export interface Episode {
  id: string;
  number: number;
  title: BilingualText;
  synopsis: BilingualText;
  durationSeconds: number;
  durationFormatted: string;
  sceneLocation: BilingualText;
  lightingMood: 'crimson' | 'amber' | 'obsidian' | 'burgundy';
  subtitles: SubtitleCue[];
  videoUrl?: string;
}

export interface DramaSeries {
  id: string;
  slug: string;
  title: BilingualText;
  tagline: BilingualText;
  synopsis: BilingualText;
  posterUrl: string;
  backdropUrl: string;
  releaseYear: number;
  genreKey: Exclude<GenreKey, 'all'>;
  genreLabel: BilingualText;
  licensingKey: Exclude<LicensingModelKey, 'all'>;
  licensingLabel: BilingualText;
  originLocation: BilingualText;
  productionStudio: BilingualText;
  director: BilingualText;
  cast: BilingualText[];
  audioLanguages: BilingualText;
  subtitleLanguages: BilingualText;
  maturityRating: string;
  totalEpisodes: number;
  avgEpisodeDuration: BilingualText;
  aspectRatioFormat: '9:16 Vertical & 16:9 Cinema';
  isFeatured: boolean;
  isLatest: boolean;
  accentHex: string;
  episodes: Episode[];
}
