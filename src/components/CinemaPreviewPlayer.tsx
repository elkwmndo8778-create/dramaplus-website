import React, { useEffect, useRef, useState } from 'react';
import {
  Play,
  Pause,
  RotateCcw,
  FastForward,
  Volume2,
  VolumeX,
  Maximize2,
  SkipBack,
  SkipForward,
} from 'lucide-react';
import { DramaSeries, Episode, Language } from '../types/drama';
import { UI_TEXT } from '../data/translations';

interface CinemaPreviewPlayerProps {
  series: DramaSeries;
  episode: Episode;
  lang: Language;
  onSelectEpisode: (episodeNumber: number) => void;
}

type SubtitleMode = 'both' | 'ar' | 'en' | 'off';
type AspectMode = 'cinema' | 'vertical';

export const CinemaPreviewPlayer: React.FC<CinemaPreviewPlayerProps> = ({
  series,
  episode,
  lang,
  onSelectEpisode,
}) => {
  const t = UI_TEXT[lang].watch;

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const imageRef = useRef<HTMLImageElement | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const gainNodeRef = useRef<GainNode | null>(null);

  const [isPlaying, setIsPlaying] = useState<boolean>(true);
  const [currentTime, setCurrentTime] = useState<number>(0);
  const [playbackRate, setPlaybackRate] = useState<number>(1);
  const [isMuted, setIsMuted] = useState<boolean>(true);
  const [subtitleMode, setSubtitleMode] = useState<SubtitleMode>(lang);
  const [aspectMode, setAspectMode] = useState<AspectMode>('cinema');
  const [imageLoaded, setImageLoaded] = useState<boolean>(false);

  // Sync default subtitle mode when global language changes
  useEffect(() => {
    setSubtitleMode(lang);
  }, [lang]);

  // Reset time when episode changes
  useEffect(() => {
    setCurrentTime(0);
    setIsPlaying(true);
  }, [episode.id]);

  // Load poster/backdrop image for procedural cinema canvas rendering
  useEffect(() => {
    setImageLoaded(false);
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.src =
      aspectMode === 'cinema' ? series.backdropUrl : series.posterUrl;
    img.onload = () => {
      imageRef.current = img;
      setImageLoaded(true);
    };
    img.onerror = () => {
      imageRef.current = null;
      setImageLoaded(false);
    };
  }, [series.backdropUrl, series.posterUrl, aspectMode]);

  // Optional subtle warm cinema drone synthesized via Web Audio API when unmuted
  useEffect(() => {
    if (!isPlaying || isMuted) {
      if (gainNodeRef.current && audioCtxRef.current) {
        gainNodeRef.current.gain.setTargetAtTime(
          0,
          audioCtxRef.current.currentTime,
          0.1
        );
      }
      return;
    }

    try {
      if (!audioCtxRef.current) {
        const AudioContextClass =
          window.AudioContext ||
          (window as unknown as { webkitAudioContext: typeof AudioContext })
            .webkitAudioContext;
        const ctx = new AudioContextClass();
        const osc1 = ctx.createOscillator();
        const osc2 = ctx.createOscillator();
        const filter = ctx.createBiquadFilter();
        const gain = ctx.createGain();

        osc1.type = 'sine';
        osc1.frequency.value = 65.41; // C2 deep cinema bass note
        osc2.type = 'triangle';
        osc2.frequency.value = 98.0; // G2 fifth harmony

        filter.type = 'lowpass';
        filter.frequency.value = 180;

        gain.gain.value = 0.03;

        osc1.connect(filter);
        osc2.connect(filter);
        filter.connect(gain);
        gain.connect(ctx.destination);

        osc1.start();
        osc2.start();

        audioCtxRef.current = ctx;
        gainNodeRef.current = gain;
      } else {
        if (audioCtxRef.current.state === 'suspended') {
          audioCtxRef.current.resume();
        }
        if (gainNodeRef.current) {
          gainNodeRef.current.gain.setTargetAtTime(
            0.03,
            audioCtxRef.current.currentTime,
            0.15
          );
        }
      }
    } catch {
      // Ignore audio context restrictions if blocked by browser
    }
  }, [isPlaying, isMuted]);

  useEffect(() => {
    return () => {
      if (audioCtxRef.current) {
        audioCtxRef.current.close().catch(() => {});
      }
    };
  }, []);

  // Playback clock timer
  useEffect(() => {
    if (!isPlaying || episode.videoUrl) return;

    const intervalMs = 100;
    const timer = window.setInterval(() => {
      setCurrentTime((prev) => {
        const next = prev + (intervalMs / 1000) * playbackRate;
        if (next >= episode.durationSeconds) {
          setIsPlaying(false);
          return episode.durationSeconds;
        }
        return next;
      });
    }, intervalMs);

    return () => window.clearInterval(timer);
  }, [isPlaying, playbackRate, episode.durationSeconds, episode.videoUrl]);

  // Procedural Anamorphic Cinema Canvas Renderer (No fabricated external video URLs)
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const width = canvas.width;
    const height = canvas.height;
    const progress =
      episode.durationSeconds > 0 ? currentTime / episode.durationSeconds : 0;

    ctx.clearRect(0, 0, width, height);

    // 1. Background base fill
    ctx.fillStyle = '#070506';
    ctx.fillRect(0, 0, width, height);

    // 2. Render slow-panning Ken Burns cinematography from real generated artwork
    if (imageLoaded && imageRef.current) {
      const img = imageRef.current;
      const zoom = 1.06 + Math.sin(progress * Math.PI) * 0.08;
      const panX = Math.cos(progress * Math.PI * 2) * (width * 0.025);
      const panY = Math.sin(progress * Math.PI) * (height * 0.02);

      const imgRatio = img.width / img.height;
      const canvasRatio = width / height;
      let drawW = width * zoom;
      let drawH = height * zoom;

      if (imgRatio > canvasRatio) {
        drawH = height * zoom;
        drawW = drawH * imgRatio;
      } else {
        drawW = width * zoom;
        drawH = drawW / imgRatio;
      }

      const offsetX = (width - drawW) / 2 + panX;
      const offsetY = (height - drawH) / 2 + panY;

      ctx.save();
      ctx.drawImage(img, offsetX, offsetY, drawW, drawH);
      ctx.restore();
    }

    // 3. Atmospheric mood color grading overlay (Burgundy / Crimson / Amber / Obsidian)
    const moodGradients: Record<
      Episode['lightingMood'],
      [string, string]
    > = {
      burgundy: ['rgba(42, 8, 16, 0.35)', 'rgba(7, 5, 6, 0.85)'],
      crimson: ['rgba(153, 27, 43, 0.28)', 'rgba(7, 5, 6, 0.85)'],
      amber: ['rgba(180, 83, 9, 0.25)', 'rgba(7, 5, 6, 0.85)'],
      obsidian: ['rgba(15, 10, 14, 0.45)', 'rgba(5, 3, 4, 0.9)'],
    };

    const [topColor, bottomColor] = moodGradients[episode.lightingMood];
    const grad = ctx.createLinearGradient(0, 0, 0, height);
    grad.addColorStop(0, topColor);
    grad.addColorStop(0.55, 'rgba(7, 5, 6, 0.2)');
    grad.addColorStop(1, bottomColor);
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, width, height);

    // 4. Subtle moving warm anamorphic light flare
    const flareX = width * (0.2 + 0.6 * progress);
    const flareY = height * 0.32;
    const radial = ctx.createRadialGradient(
      flareX,
      flareY,
      10,
      flareX,
      flareY,
      width * 0.45
    );
    radial.addColorStop(0, 'rgba(217, 119, 6, 0.14)');
    radial.addColorStop(0.5, 'rgba(200, 30, 50, 0.06)');
    radial.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = radial;
    ctx.fillRect(0, 0, width, height);

    // 5. Top-left quiet watermark-free cinema timecode & scene slate header inside frame
    ctx.fillStyle = 'rgba(245, 242, 242, 0.72)';
    ctx.font = '500 13px "JetBrains Mono", monospace';
    const timecodeStr = formatTimecode(currentTime);
    ctx.fillText(
      `REC · EP ${String(episode.number).padStart(2, '0')} · ${timecodeStr}`,
      24,
      34
    );
  }, [
    currentTime,
    episode.durationSeconds,
    episode.lightingMood,
    episode.number,
    imageLoaded,
    aspectMode,
  ]);

  const activeCue = episode.subtitles.find(
    (cue) => currentTime >= cue.startTime && currentTime <= cue.endTime
  );

  const handleFullscreen = () => {
    if (!containerRef.current) return;
    if (!document.fullscreenElement) {
      containerRef.current.requestFullscreen().catch(() => {});
    } else {
      document.exitFullscreen().catch(() => {});
    }
  };

  const hasPrev = episode.number > 1;
  const hasNext = episode.number < series.episodes.length;

  return (
    <div className="space-y-4">
      {/* Main Theater Viewport Container */}
      <div
        ref={containerRef}
        className="relative bg-[#050304] border border-[#2C1218] rounded-lg overflow-hidden select-none"
      >
        {/* Top Player Toolbar: Scene Setting + Aspect Ratio Switch */}
        <div className="flex flex-wrap items-center justify-between gap-2 px-3 sm:px-4 py-2.5 bg-[#0C0507] border-b border-[#220E13] text-xs text-[#B8A6A9]">
          <div className="flex flex-wrap items-center gap-1.5 min-w-0">
            <span className="font-semibold text-white truncate">
              {series.title[lang]}
            </span>
            <span aria-hidden="true">·</span>
            <span className="shrink-0">
              {lang === 'en' ? `Episode ${episode.number}` : `الحلقة ${episode.number}`}
            </span>
            <span aria-hidden="true">·</span>
            <span className="text-[#9E888C] truncate">
              {episode.sceneLocation[lang]}
            </span>
          </div>

          {/* Interactive Aspect Ratio Segmented Control */}
          <div className="flex items-center gap-1 bg-[#16080C] p-1 rounded-md border border-[#2B1218] shrink-0">
            <button
              type="button"
              onClick={() => setAspectMode('cinema')}
              className={`px-2.5 py-1 rounded text-xs font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                aspectMode === 'cinema'
                  ? 'bg-[#C81E32] text-white'
                  : 'text-[#B8A6A9] hover:text-white'
              }`}
            >
              {t.aspectModeCinema}
            </button>
            <button
              type="button"
              onClick={() => setAspectMode('vertical')}
              className={`px-2.5 py-1 rounded text-xs font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                aspectMode === 'vertical'
                  ? 'bg-[#C81E32] text-white'
                  : 'text-[#B8A6A9] hover:text-white'
              }`}
            >
              {t.aspectModeVertical}
            </button>
          </div>
        </div>

        {/* Canvas Viewport (16:9 Cinema or 9:16 Vertical Short-Drama Frame) */}
        <div className="relative flex items-center justify-center bg-[#040203] px-2 py-0 overflow-hidden">
          <div
            onClick={() => setIsPlaying((p) => !p)}
            className={`relative cursor-pointer overflow-hidden ${
              aspectMode === 'cinema'
                ? 'w-full aspect-video max-h-[560px]'
                : 'w-full max-w-[265px] sm:max-w-[350px] aspect-[9/16] my-4 rounded-lg border border-[#32141B]'
            }`}
          >
            {episode.videoUrl ? (
              <video
                key={episode.id}
                src={episode.videoUrl}
                controls
                playsInline
                preload="metadata"
                className="w-full h-full object-contain bg-black"
                aria-label={`${series.title[lang]} - ${episode.title[lang]}`}
              />
            ) : (
              <canvas
                ref={canvasRef}
                width={aspectMode === 'cinema' ? 1280 : 720}
                height={aspectMode === 'cinema' ? 720 : 1280}
                className="w-full h-full object-cover block"
              />
            )}

            {/* Synchronized Bilingual Subtitles Overlay */}
            {subtitleMode !== 'off' && activeCue && (
              <div className="absolute bottom-6 inset-x-4 flex flex-col items-center text-center pointer-events-none">
                <div className="bg-[#070506]/85 backdrop-blur-xs px-4 py-2.5 rounded border border-[#3A161E] max-w-2xl space-y-1">
                  <div className="text-[11px] font-medium text-[#F59E0B]">
                    {activeCue.speaker[lang]}
                  </div>
                  {(subtitleMode === 'both' || subtitleMode === 'ar') && (
                    <p
                      dir="rtl"
                      className="text-sm sm:text-base font-medium text-white leading-snug"
                    >
                      {activeCue.text.ar}
                    </p>
                  )}
                  {(subtitleMode === 'both' || subtitleMode === 'en') && (
                    <p
                      dir="ltr"
                      className="text-xs sm:text-sm text-[#D4C5C7] leading-snug"
                    >
                      {activeCue.text.en}
                    </p>
                  )}
                </div>
              </div>
            )}

            {/* Center Play Overlay when paused */}
            {!episode.videoUrl && !isPlaying && (
              <div className="absolute inset-0 bg-black/45 flex items-center justify-center">
                <div className="w-16 h-16 rounded-full bg-[#C81E32] text-white flex items-center justify-center shadow-lg">
                  <Play className="w-7 h-7 fill-current" />
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Legacy preview transport controls are only used by the explicit sample preview. */}
        {!episode.videoUrl && <div className="p-4 bg-[#0D0608] border-t border-[#240F14] space-y-3">
          {/* Interactive Scrub Timeline */}
          <div className="flex items-center gap-3">
            <span className="text-xs font-mono-tabular text-[#B8A6A9] w-12 text-end shrink-0">
              {formatTimeSimple(currentTime)}
            </span>
            <input
              type="range"
              min={0}
              max={episode.durationSeconds}
              step={0.5}
              value={currentTime}
              onChange={(e) => setCurrentTime(Number(e.target.value))}
              aria-label="Episode playback timeline"
              className="w-full h-1.5 bg-[#2A1117] accent-[#C81E32] rounded-lg cursor-pointer"
            />
            <span className="text-xs font-mono-tabular text-[#8F7A7E] w-12 shrink-0">
              {episode.durationFormatted}
            </span>
          </div>

          {/* Control Buttons Bar */}
          <div className="flex flex-wrap items-center justify-between gap-4">
            {/* Left Transport Controls */}
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setIsPlaying((p) => !p)}
                className="px-3.5 py-2 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap shrink-0"
              >
                {isPlaying ? (
                  <>
                    <Pause className="w-3.5 h-3.5 fill-current" />
                    <span>{lang === 'en' ? 'Pause' : 'إيقاف مؤقت'}</span>
                  </>
                ) : (
                  <>
                    <Play className="w-3.5 h-3.5 fill-current" />
                    <span>{lang === 'en' ? 'Play' : 'تشغيل'}</span>
                  </>
                )}
              </button>

              <button
                type="button"
                onClick={() =>
                  setCurrentTime((tVal) => Math.max(0, tVal - 10))
                }
                title="-10s"
                className="p-2 rounded-md bg-[#180A0E] hover:bg-[#261016] text-[#D4C5C7] hover:text-white transition-colors cursor-pointer"
              >
                <RotateCcw className="w-4 h-4" />
              </button>

              <button
                type="button"
                onClick={() =>
                  setCurrentTime((tVal) =>
                    Math.min(episode.durationSeconds, tVal + 10)
                  )
                }
                title="+10s"
                className="p-2 rounded-md bg-[#180A0E] hover:bg-[#261016] text-[#D4C5C7] hover:text-white transition-colors cursor-pointer"
              >
                <FastForward className="w-4 h-4" />
              </button>

              <button
                type="button"
                disabled={!hasPrev}
                onClick={() => hasPrev && onSelectEpisode(episode.number - 1)}
                title={t.prevEpisode}
                className="p-2 rounded-md bg-[#180A0E] hover:bg-[#261016] disabled:opacity-35 text-[#D4C5C7] hover:text-white transition-colors cursor-pointer disabled:cursor-not-allowed"
              >
                <SkipBack className="w-4 h-4" />
              </button>

              <button
                type="button"
                disabled={!hasNext}
                onClick={() => hasNext && onSelectEpisode(episode.number + 1)}
                title={t.nextEpisode}
                className="p-2 rounded-md bg-[#180A0E] hover:bg-[#261016] disabled:opacity-35 text-[#D4C5C7] hover:text-white transition-colors cursor-pointer disabled:cursor-not-allowed"
              >
                <SkipForward className="w-4 h-4" />
              </button>

              <button
                type="button"
                onClick={() => setIsMuted((m) => !m)}
                aria-label={isMuted ? 'Unmute ambient audio' : 'Mute ambient audio'}
                className="p-2 rounded-md bg-[#180A0E] hover:bg-[#261016] text-[#D4C5C7] hover:text-white transition-colors cursor-pointer"
              >
                {isMuted ? (
                  <VolumeX className="w-4 h-4" />
                ) : (
                  <Volume2 className="w-4 h-4 text-[#F59E0B]" />
                )}
              </button>
            </div>

            {/* Right Subtitle Mode, Playback Speed & Fullscreen */}
            <div className="flex flex-wrap items-center gap-2">
              {/* Subtitle Toggle Buttons */}
              <div className="flex items-center gap-1 bg-[#16080C] p-1 rounded-md border border-[#281117]">
                {(
                  [
                    { key: 'both', label: t.subtitlesBoth },
                    { key: 'ar', label: t.subtitlesAr },
                    { key: 'en', label: t.subtitlesEn },
                    { key: 'off', label: t.subtitlesOff },
                  ] as { key: SubtitleMode; label: string }[]
                ).map((sub) => (
                  <button
                    key={sub.key}
                    type="button"
                    onClick={() => setSubtitleMode(sub.key)}
                    className={`px-2 py-1 rounded text-[11px] font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                      subtitleMode === sub.key
                        ? 'bg-[#2E1118] text-white'
                        : 'text-[#9E888C] hover:text-white'
                    }`}
                  >
                    {sub.label}
                  </button>
                ))}
              </div>

              {/* Speed Cycle Button */}
              <button
                type="button"
                onClick={() =>
                  setPlaybackRate((r) => (r === 1 ? 1.25 : r === 1.25 ? 1.5 : 1))
                }
                className="px-2.5 py-1.5 rounded-md bg-[#16080C] border border-[#281117] text-xs font-mono-tabular text-[#D4C5C7] hover:text-white cursor-pointer whitespace-nowrap shrink-0"
              >
                {playbackRate}x
              </button>

              {/* Fullscreen Trigger */}
              <button
                type="button"
                onClick={handleFullscreen}
                aria-label="Toggle Fullscreen"
                className="p-2 rounded-md bg-[#16080C] border border-[#281117] text-[#D4C5C7] hover:text-white cursor-pointer"
              >
                <Maximize2 className="w-4 h-4" />
              </button>
            </div>
          </div>
        </div>}
      </div>

      {/* Quiet Unboxed Demonstration Engine Notice */}
      {!episode.videoUrl && <p className="text-xs text-[#8F7A7E]">{t.demoPlayerNotice}</p>}
    </div>
  );
};

function formatTimeSimple(seconds: number): string {
  const s = Math.floor(seconds);
  const mins = Math.floor(s / 60);
  const secs = s % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function formatTimecode(seconds: number): string {
  const s = Math.floor(seconds);
  const mins = Math.floor(s / 60);
  const secs = s % 60;
  const frames = Math.floor((seconds - s) * 24);
  return `00:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}:${String(frames).padStart(2, '0')}`;
}
