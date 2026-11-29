'use client';

import React, { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import {
  AnimatePresence,
  motion,
  useMotionValue,
  useScroll,
  useSpring,
  useTransform,
} from 'motion/react';
import {
  ArrowDown,
  ArrowRight,
  BadgeCheck,
  Check,
  CheckCircle2,
  Compass,
  Download,
  Headphones,
  Home,
  Library,
  Lock,
  MessageSquareText,
  Minus,
  Pause,
  Pin,
  Play,
  Plus,
  Reply,
  Search,
  ShieldCheck,
  Sliders,
  Smartphone,
  Terminal,
  Trophy,
  Volume2,
  WifiOff,
  Wrench,
} from 'lucide-react';

interface AppReleaseData {
  maintenance: boolean;
  version: string;
  downloadUrl: string;
  fileSizeMb: number | string;
  publishedAt?: string | null;
}

const LOGO_URL = [
  'https://i',
  'ibb',
  'co/zVTpRV9L/Proyek-Baru-598-652-F167.png',
].join('.');

const FALLBACK_DOWNLOAD_URL = '#';

type FeatureTabKey = 'audio' | 'equalizer' | 'chat' | 'offline';

const FEATURE_TABS: {
  key: FeatureTabKey;
  title: string;
  subtitle: string;
  tag: string;
}[] = [
  {
    key: 'audio',
    title: 'Audio 24/7',
    subtitle:
      'Streaming audio latensi rendah dengan layanan foreground Android Native yang tetap stabil meski layar terkunci.',
    tag: 'FOREGROUND SERVICE',
  },
  {
    key: 'equalizer',
    title: 'Equalizer 5-Band',
    subtitle:
      'Kontur frekuensi 60Hz hingga 14kHz terisolasi di pipeline audio NueTify tanpa mengganggu aplikasi lain.',
    tag: 'DSP ISOLATED',
  },
  {
    key: 'chat',
    title: 'Global Chat',
    subtitle:
      'Ruang obrolan real-time bersama komunitas pendengar lengkap dengan lencana developer, jam dengar, dan pin pesan.',
    tag: 'REAL-TIME WS',
  },
  {
    key: 'offline',
    title: 'Mode Offline',
    subtitle:
      'Simpan trek pilihan langsung ke penyimpanan lokal terenkripsi untuk diputar kapan saja tanpa kuota.',
    tag: 'LOCAL CACHE',
  },
];

const FAQ_ITEMS: { q: string; a: string }[] = [
  {
    q: 'Apakah NueTify tersedia untuk iOS atau Desktop?',
    a: 'Saat ini NueTify dibangun 100% khusus sebagai aplikasi Android Native untuk memastikan integrasi penuh dengan AudioTrack, Equalizer DSP perangkat, dan Background Foreground Service yang stabil 24/7.',
  },
  {
    q: 'Bagaimana cara kerja pembaruan otomatis di dalam aplikasi?',
    a: 'NueTify terhubung langsung dengan endpoint rilis resmi kami. Saat versi baru tersedia, aplikasi menampilkan notifikasi pembaruan dan mengunduh paket APK resmi secara langsung tanpa perlu mencari tautan manual.',
  },
  {
    q: 'Apakah Equalizer 5-Band memengaruhi suara aplikasi lain?',
    a: 'Tidak. Pipeline Equalizer 5-Band NueTify terisolasi pada AudioSessionId milik NueTify sendiri, sehingga profil suara Anda tidak bocor ke notifikasi sistem atau pemutar media lain.',
  },
  {
    q: 'Bagaimana sistem integritas Leaderboard menghitung jam dengar?',
    a: 'Setiap sesi pemutaran divalidasi oleh sistem anti-cheat dengan ambang batas pemutaran nyata minimal 30 detik, deteksi lompatan waktu tidak wajar, dan sinkronisasi cloud real-time.',
  },
  {
    q: 'Apakah Mode Offline membutuhkan koneksi internet saat memutar ulang?',
    a: 'Tidak. Trek yang sudah diunduh ke brankas offline lokal dapat diputar tanpa koneksi internet. Progres pemutaran akan disinkronkan ulang saat perangkat kembali daring.',
  },
  {
    q: 'Bagaimana keamanan data akun dan riwayat obrolan Global Chat?',
    a: 'Seluruh trafik terenkripsi TLS, pesan Global Chat melewati filter kata terlarang otomatis, dan data pribadi dikelola sesuai Kebijakan Privasi resmi PT Nueva Group.',
  },
];

function ExtrudedLogoWord({
  scrollProgress,
  mouseX,
  mouseY,
}: {
  scrollProgress: ReturnType<typeof useScroll>['scrollYProgress'];
  mouseX: ReturnType<typeof useMotionValue<number>>;
  mouseY: ReturnType<typeof useMotionValue<number>>;
}) {
  const springConfig = { stiffness: 120, damping: 18, mass: 0.6 };
  const smoothX = useSpring(mouseX, springConfig);
  const smoothY = useSpring(mouseY, springConfig);

  const rotateY = useTransform(smoothX, [-0.5, 0.5], [-10, 10]);
  const rotateX = useTransform(smoothY, [-0.5, 0.5], [8, -8]);
  const parallaxY = useTransform(scrollProgress, [0, 0.35], [0, -28]);

  const depthLayers = [8, 6, 4, 2];

  return (
    <motion.div
      style={{
        perspective: 1200,
        y: parallaxY,
      }}
      className="relative inline-block select-none"
    >
      <motion.div
        style={{
          rotateX,
          rotateY,
          transformStyle: 'preserve-3d',
        }}
        className="relative inline-block"
      >
        {depthLayers.map((z, idx) => (
          <span
            key={z}
            aria-hidden="true"
            style={{
              transform: `translateZ(-${z * 2}px) translate(${z * 0.5}px, ${z * 0.5}px)`,
              opacity: 0.16 + idx * 0.08,
            }}
            className="pointer-events-none absolute inset-0 font-black tracking-tighter text-[#71717A]"
          >
            NueTify
          </span>
        ))}
        <span
          style={{ transform: 'translateZ(12px)' }}
          className="relative block bg-gradient-to-b from-white via-[#E4E4E7] to-[#A1A1AA] bg-clip-text font-black tracking-tighter text-transparent drop-shadow-[0_12px_32px_rgba(0,0,0,0.9)]"
        >
          NueTify
        </span>
      </motion.div>
    </motion.div>
  );
}

export function WebLandingPage() {
  const [release, setRelease] = useState<AppReleaseData>({
    maintenance: false,
    version: 'v1.0.0',
    downloadUrl: FALLBACK_DOWNLOAD_URL,
    fileSizeMb: '-',
  });
  const [isScrolled, setIsScrolled] = useState(false);
  const [activeFeature, setActiveFeature] = useState<FeatureTabKey>('audio');
  const [heroNav, setHeroNav] = useState<string>('Beranda');
  const [isPlaying, setIsPlaying] = useState(true);
  const [openFaq, setOpenFaq] = useState<number | null>(0);
  const [eqPreset, setEqPreset] = useState<'Flat' | 'Bass Boost' | 'Vocal' | 'Night' | 'Custom'>('Bass Boost');
  const [antiCheatEnabled, setAntiCheatEnabled] = useState(true);
  const [filterEnabled, setFilterEnabled] = useState(true);

  const heroRef = useRef<HTMLDivElement | null>(null);
  const { scrollYProgress } = useScroll();
  const mouseX = useMotionValue(0);
  const mouseY = useMotionValue(0);

  useEffect(() => {
    const onScroll = () => {
      setIsScrolled(window.scrollY > 80);
    };
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  useEffect(() => {
    let active = true;
    fetch('/api/app-release')
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (!active || !data) return;
        setRelease({
          maintenance: Boolean(data.maintenance),
          version:
            typeof data.version === 'string' && data.version
              ? data.version
              : 'v1.0.0',
          downloadUrl:
            typeof data.downloadUrl === 'string' && data.downloadUrl
              ? data.downloadUrl
              : FALLBACK_DOWNLOAD_URL,
          fileSizeMb: data.fileSizeMb ?? '-',
          publishedAt: data.publishedAt ?? null,
        });
      })
      .catch(() => {
        if (!active) return;
        setRelease((prev) => ({
          ...prev,
          downloadUrl: prev.downloadUrl || FALLBACK_DOWNLOAD_URL,
        }));
      });
    return () => {
      active = false;
    };
  }, []);

  const handleHeroPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!heroRef.current) return;
    const rect = heroRef.current.getBoundingClientRect();
    const nx = (e.clientX - rect.left) / rect.width - 0.5;
    const ny = (e.clientY - rect.top) / rect.height - 0.5;
    mouseX.set(nx);
    mouseY.set(ny);
  };

  const handleHeroPointerLeave = () => {
    mouseX.set(0);
    mouseY.set(0);
  };

  const eqHeights: Record<typeof eqPreset, number[]> = {
    Flat: [52, 52, 52, 52, 52],
    'Bass Boost': [88, 74, 48, 56, 62],
    Vocal: [36, 48, 84, 78, 54],
    Night: [62, 54, 44, 38, 32],
    Custom: [76, 58, 66, 82, 70],
  };

  return (
    <div className="min-h-screen bg-[#0E0E0E] text-[#FAFAFA] antialiased selection:bg-white selection:text-[#0E0E0E]">
      {/* Sticky Floating Navbar (muncul halus saat scrollY > 80) */}
      <AnimatePresence>
        {isScrolled && (
          <motion.header
            initial={{ opacity: 0, y: -16 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -16 }}
            transition={{ duration: 0.22, ease: 'easeOut' }}
            className="fixed inset-x-0 top-0 z-50 border-b border-[#242424] bg-[#0E0E0E]/90 backdrop-blur-md"
          >
            <div className="mx-auto flex h-14 max-w-6xl items-center justify-between px-4 sm:px-6">
              <a href="#" className="flex items-center gap-2.5">
                <img
                  src={LOGO_URL}
                  alt="NueTify"
                  className="h-6 w-6 rounded-[2px] object-contain"
                />
                <span className="text-sm font-bold tracking-tight text-white">
                  NueTify
                </span>
              </a>

              <nav className="hidden items-center gap-7 text-xs font-medium text-[#A1A1AA] md:flex">
                <a href="#preview" className="transition-colors hover:text-white">
                  Preview
                </a>
                <a href="#fitur" className="transition-colors hover:text-white">
                  Fitur
                </a>
                <a href="#keamanan" className="transition-colors hover:text-white">
                  Keamanan
                </a>
                <a href="#faq" className="transition-colors hover:text-white">
                  FAQ
                </a>
              </nav>

              <div className="flex items-center gap-3">
                <span className="hidden font-mono text-[11px] text-[#A1A1AA] sm:inline-block">
                  {release.version}
                </span>
                {release.maintenance ? (
                  <span className="inline-flex items-center gap-1.5 rounded-[2px] border border-[#242424] bg-[#161616] px-3 py-1.5 font-mono text-[11px] font-medium text-[#C0C0C0]">
                    <Wrench className="h-3 w-3" />
                    MAINTENANCE
                  </span>
                ) : (
                  <a
                    href={release.downloadUrl}
                    className="inline-flex items-center gap-1.5 rounded-[2px] bg-white px-3.5 py-1.5 font-mono text-[11px] font-bold tracking-wide text-[#0E0E0E] transition-colors hover:bg-[#E4E4E7]"
                  >
                    UNDUH ANDROID ↓
                  </a>
                )}
              </div>
            </div>
          </motion.header>
        )}
      </AnimatePresence>

      {/* Seksi 1 — Hero Section */}
      <section
        ref={heroRef}
        onPointerMove={handleHeroPointerMove}
        onPointerLeave={handleHeroPointerLeave}
        className="relative overflow-hidden border-b border-[#242424] pb-24 pt-14 sm:pt-20"
      >
        {/* Latar matriks titik / ASCII samar */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 opacity-40"
          style={{
            backgroundImage:
              'radial-gradient(rgba(192,192,192,0.18) 1px, transparent 1px)',
            backgroundSize: '22px 22px',
          }}
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-44 bg-gradient-to-b from-[#0E0E0E] via-transparent to-transparent"
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 bottom-0 h-40 bg-gradient-to-t from-[#0E0E0E] to-transparent"
        />

        <div className="relative mx-auto max-w-6xl px-4 sm:px-6">
          {/* Top Bar Minimalis */}
          <div className="mb-14 flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <img
                src={LOGO_URL}
                alt="NueTify"
                className="h-7 w-7 rounded-[2px] object-contain"
              />
              <span className="text-sm font-bold tracking-tight text-white">
                NueTify
              </span>
              <span className="hidden border-l border-[#242424] pl-2.5 font-mono text-[11px] text-[#71717A] sm:inline-block">
                PT NUEVA GROUP
              </span>
            </div>

            <div className="flex items-center gap-6 text-xs text-[#A1A1AA]">
              <a href="#preview" className="hidden transition-colors hover:text-white sm:inline-block">
                Preview
              </a>
              <a href="#fitur" className="hidden transition-colors hover:text-white sm:inline-block">
                Fitur
              </a>
              <a href="#keamanan" className="hidden transition-colors hover:text-white sm:inline-block">
                Keamanan
              </a>
              <a href="#faq" className="transition-colors hover:text-white">
                FAQ
              </a>
            </div>
          </div>

          {/* Announcement Box */}
          <div className="mx-auto max-w-4xl text-center">
            <div className="mb-7 inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-3.5 py-1.5 font-mono text-xs text-[#C0C0C0]">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              <span>
                NueTify {release.version} kini tersedia khusus Android Native →
              </span>
            </div>

            {/* Headline 3D Extruded + Subheadline */}
            <h1 className="text-5xl font-black tracking-tight text-white sm:text-7xl">
              <ExtrudedLogoWord
                scrollProgress={scrollYProgress}
                mouseX={mouseX}
                mouseY={mouseY}
              />
              <span className="mt-2 block text-3xl font-semibold tracking-tight text-[#C0C0C0] sm:text-5xl">
                Dengarkan Musik Tanpa Batas.
              </span>
            </h1>

            <p className="mx-auto mt-6 max-w-2xl text-sm leading-relaxed text-[#A1A1AA] sm:text-base">
              Pemutar musik Android Native persembahan PT Nueva Group dengan
              Audio 24/7, Equalizer 5-Band terisolasi, Global Chat real-time,
              dan Mode Offline berkecepatan tinggi.
            </p>

            {/* CTA Buttons */}
            <div className="mt-9 flex flex-wrap items-center justify-center gap-3">
              {release.maintenance ? (
                <div className="inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-6 py-3 font-mono text-xs font-semibold text-[#C0C0C0]">
                  <Wrench className="h-4 w-4" />
                  Rilis Sedang Maintenance ({release.version})
                </div>
              ) : (
                <a
                  href={release.downloadUrl}
                  className="inline-flex items-center gap-2.5 rounded-[2px] bg-white px-6 py-3 text-xs font-bold tracking-wide text-[#0E0E0E] transition-colors hover:bg-[#E4E4E7]"
                >
                  <span>Unduh untuk Android ↓</span>
                  <span className="border-l border-[#0E0E0E]/20 pl-2.5 font-mono text-[11px] font-medium text-[#3F3F46]">
                    {release.version} · {release.fileSizeMb} MB
                  </span>
                </a>
              )}

              <a
                href="#preview"
                className="inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-5 py-3 text-xs font-medium text-[#C0C0C0] transition-colors hover:border-[#3F3F46] hover:text-white"
              >
                Lihat Preview
              </a>
              <a
                href="#faq"
                className="inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-5 py-3 text-xs font-medium text-[#C0C0C0] transition-colors hover:border-[#3F3F46] hover:text-white"
              >
                FAQ
              </a>
            </div>
          </div>

          {/* Hero App Showcase Window */}
          <motion.div
            id="preview"
            initial={{ opacity: 0, y: 24 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.55, delay: 0.1 }}
            className="mx-auto mt-16 max-w-5xl overflow-hidden rounded-xl border border-[#242424] bg-[#141414] shadow-[0_30px_90px_rgba(0,0,0,0.85)]"
          >
            {/* Window Top Chrome */}
            <div className="flex items-center justify-between border-b border-[#242424] bg-[#161616] px-4 py-2.5">
              <div className="flex items-center gap-2">
                <span className="h-2.5 w-2.5 rounded-full bg-[#2A2A2A]" />
                <span className="h-2.5 w-2.5 rounded-full bg-[#2A2A2A]" />
                <span className="h-2.5 w-2.5 rounded-full bg-[#2A2A2A]" />
                <span className="ml-2 font-mono text-[11px] text-[#71717A]">
                  nuetify-android · {release.version}
                </span>
              </div>
              <div className="flex items-center gap-2 font-mono text-[11px] text-[#A1A1AA]">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                AUDIO 24/7 AKTIF
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-12">
              {/* Sidebar Kiri */}
              <aside className="border-b border-[#242424] bg-[#111111] p-4 md:col-span-3 md:border-b-0 md:border-r">
                <div className="mb-4 px-2 font-mono text-[10px] uppercase tracking-widest text-[#71717A]">
                  Navigasi Aplikasi
                </div>
                <div className="grid grid-cols-2 gap-1 sm:grid-cols-3 md:grid-cols-1">
                  {[
                    { label: 'Beranda', icon: Home },
                    { label: 'Cari', icon: Search },
                    { label: 'Jelajah', icon: Compass },
                    { label: 'Library', icon: Library },
                    { label: 'Global Chat', icon: MessageSquareText },
                    { label: 'Leaderboard', icon: Trophy },
                  ].map((item) => {
                    const Icon = item.icon;
                    const active = heroNav === item.label;
                    return (
                      <button
                        key={item.label}
                        type="button"
                        onClick={() => setHeroNav(item.label)}
                        className={`flex items-center gap-2.5 rounded-[2px] px-3 py-2 text-left text-xs transition-colors ${
                          active
                            ? 'bg-[#1C1C1C] font-semibold text-white'
                            : 'text-[#A1A1AA] hover:bg-[#161616] hover:text-white'
                        }`}
                      >
                        <Icon className="h-3.5 w-3.5" />
                        <span>{item.label}</span>
                      </button>
                    );
                  })}
                </div>
              </aside>

              {/* Area Kanan: Now Playing + Audio 24/7 + Equalizer */}
              <div className="p-6 md:col-span-9">
                <div className="flex flex-col justify-between gap-6 lg:flex-row lg:items-center">
                  <div className="flex items-center gap-4">
                    <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-xl border border-[#242424] bg-[#1C1C1C]">
                      <Headphones className="h-7 w-7 text-[#C0C0C0]" />
                    </div>
                    <div>
                      <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-[#A1A1AA]">
                        <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                        NOW PLAYING · {heroNav.toUpperCase()}
                      </div>
                      <h3 className="mt-1 text-lg font-bold text-white">
                        Midnight Monochrome (24/7 Lossless Stream)
                      </h3>
                      <p className="text-xs text-[#A1A1AA]">
                        PT Nueva Audio Lab · 320 kbps Native Pipeline
                      </p>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => setIsPlaying((p) => !p)}
                    className="inline-flex w-fit items-center gap-2 rounded-[2px] bg-white px-4 py-2 text-xs font-bold text-[#0E0E0E] transition-colors hover:bg-[#E4E4E7]"
                  >
                    {isPlaying ? (
                      <>
                        <Pause className="h-3.5 w-3.5" /> Jeda
                      </>
                    ) : (
                      <>
                        <Play className="h-3.5 w-3.5" /> Putar
                      </>
                    )}
                  </button>
                </div>

                {/* Progress Bar */}
                <div className="mt-6">
                  <div className="h-1 w-full overflow-hidden bg-[#242424]">
                    <div className="h-full w-2/3 bg-white" />
                  </div>
                  <div className="mt-2 flex justify-between font-mono text-[11px] text-[#71717A]">
                    <span>02:14</span>
                    <span>03:42</span>
                  </div>
                </div>

                {/* Equalizer & 24/7 Live Strip */}
                <div className="mt-6 grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-4">
                    <div className="mb-3 flex items-center justify-between">
                      <span className="font-mono text-[11px] text-[#C0C0C0]">
                        EQUALIZER 5-BAND
                      </span>
                      <span className="font-mono text-[10px] text-[#71717A]">
                        {eqPreset.toUpperCase()}
                      </span>
                    </div>
                    <div className="flex h-16 items-end justify-between gap-2">
                      {['60Hz', '230Hz', '910Hz', '3.6kHz', '14kHz'].map(
                        (band, i) => (
                          <div
                            key={band}
                            className="flex flex-1 flex-col items-center gap-1.5"
                          >
                            <div className="flex h-11 w-full items-end justify-center bg-[#0E0E0E] p-1">
                              <div
                                style={{
                                  height: `${eqHeights[eqPreset][i]}%`,
                                }}
                                className="w-full bg-[#C0C0C0] transition-all duration-300"
                              />
                            </div>
                            <span className="font-mono text-[9px] text-[#71717A]">
                              {band}
                            </span>
                          </div>
                        )
                      )}
                    </div>
                  </div>

                  <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-4">
                    <div className="mb-3 flex items-center justify-between">
                      <span className="font-mono text-[11px] text-[#C0C0C0]">
                        FOREGROUND AUDIO 24/7
                      </span>
                      <span className="inline-flex items-center gap-1.5 font-mono text-[10px] text-emerald-400">
                        <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                        STABIL
                      </span>
                    </div>
                    <div className="space-y-2 text-xs text-[#A1A1AA]">
                      <div className="flex items-center justify-between border-b border-[#242424] pb-1.5">
                        <span>WakeLock & AudioFocus</span>
                        <span className="font-mono text-white">AKTIF</span>
                      </div>
                      <div className="flex items-center justify-between border-b border-[#242424] pb-1.5">
                        <span>Isolasi Session DSP</span>
                        <span className="font-mono text-white">TERISOLASI</span>
                      </div>
                      <div className="flex items-center justify-between">
                        <span>Buffer Latensi</span>
                        <span className="font-mono text-white">12 ms</span>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </motion.div>
        </div>
      </section>

      {/* Seksi 2 — Interactive Split Feature Showcase (30% Kiri Tab - 70% Kanan Mockup) */}
      <section id="fitur" className="border-b border-[#242424] py-24">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="mb-12 max-w-2xl">
            <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
              ARSITEKTUR FITUR
            </span>
            <h2 className="mt-3 text-3xl font-bold tracking-tight text-white sm:text-4xl">
              Dirancang khusus untuk ketahanan Android Native.
            </h2>
          </div>

          <div className="flex flex-col gap-8 lg:flex-row lg:gap-10">
            {/* Kiri 30%: 4 Tab Vertikal dengan Garis Indikator */}
            <div className="flex flex-col lg:w-[30%]">
              {FEATURE_TABS.map((tab) => {
                const isActive = activeFeature === tab.key;
                return (
                  <button
                    key={tab.key}
                    type="button"
                    onClick={() => setActiveFeature(tab.key)}
                    className={`border-l-2 py-4 pl-5 text-left transition-colors ${
                      isActive
                        ? 'border-white bg-[#141414]/60'
                        : 'border-white/10 hover:border-white/30'
                    }`}
                  >
                    <div className="font-mono text-[10px] tracking-widest text-[#71717A]">
                      {tab.tag}
                    </div>
                    <div
                      className={`mt-1 text-base font-semibold ${
                        isActive ? 'text-white' : 'text-[#A1A1AA]'
                      }`}
                    >
                      {tab.title}
                    </div>
                    <p className="mt-1.5 text-xs leading-relaxed text-[#71717A]">
                      {tab.subtitle}
                    </p>
                  </button>
                );
              })}
            </div>

            {/* Kanan 70%: Panel Mockup Interaktif */}
            <div className="lg:w-[70%]">
              <div className="min-h-[360px] rounded-[2px] border border-[#242424] bg-[#141414] p-6 sm:p-8">
                <AnimatePresence mode="wait">
                  {activeFeature === 'audio' && (
                    <motion.div
                      key="audio"
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -10 }}
                      transition={{ duration: 0.2 }}
                      className="space-y-6"
                    >
                      <div className="flex items-center justify-between border-b border-[#242424] pb-4">
                        <div className="flex items-center gap-2.5">
                          <Volume2 className="h-4 w-4 text-white" />
                          <span className="font-mono text-xs font-semibold text-white">
                            FOREGROUND_AUDIO_DAEMON
                          </span>
                        </div>
                        <span className="inline-flex items-center gap-1.5 font-mono text-[11px] text-emerald-400">
                          <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                          24/7 CONNECTED
                        </span>
                      </div>

                      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                        {[
                          { label: 'Bitrate Adaptif', val: '320 kbps' },
                          { label: 'Uptime Sesi', val: '24j 00m' },
                          { label: 'Drop Frame', val: '0.00%' },
                        ].map((stat) => (
                          <div
                            key={stat.label}
                            className="rounded-[2px] border border-[#242424] bg-[#161616] p-4"
                          >
                            <div className="text-[11px] text-[#71717A]">
                              {stat.label}
                            </div>
                            <div className="mt-1 font-mono text-lg font-bold text-white">
                              {stat.val}
                            </div>
                          </div>
                        ))}
                      </div>

                      <div className="rounded-[2px] border border-[#242424] bg-[#0E0E0E] p-4 font-mono text-xs text-[#A1A1AA]">
                        <div>[service] MediaSessionCompat attached</div>
                        <div className="mt-1 text-white">
                          [audio] PARTIAL_WAKE_LOCK · buffer locked at 12ms
                        </div>
                      </div>
                    </motion.div>
                  )}

                  {activeFeature === 'equalizer' && (
                    <motion.div
                      key="equalizer"
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -10 }}
                      transition={{ duration: 0.2 }}
                      className="space-y-6"
                    >
                      <div className="flex items-center justify-between border-b border-[#242424] pb-4">
                        <div className="flex items-center gap-2.5">
                          <Sliders className="h-4 w-4 text-white" />
                          <span className="font-mono text-xs font-semibold text-white">
                            DSP_5BAND_ISOLATED
                          </span>
                        </div>
                        <span className="font-mono text-[11px] text-[#A1A1AA]">
                          PRESET: {eqPreset.toUpperCase()}
                        </span>
                      </div>

                      <div className="flex h-40 items-end gap-4 rounded-[2px] border border-[#242424] bg-[#0E0E0E] p-5">
                        {['60Hz', '230Hz', '910Hz', '3.6kHz', '14kHz'].map(
                          (freq, idx) => (
                            <div
                              key={freq}
                              className="flex flex-1 flex-col items-center gap-2"
                            >
                              <div className="flex h-24 w-full items-end justify-center bg-[#161616] p-1.5">
                                <div
                                  style={{
                                    height: `${eqHeights[eqPreset][idx]}%`,
                                  }}
                                  className="w-full bg-white transition-all duration-300"
                                />
                              </div>
                              <span className="font-mono text-[10px] text-[#71717A]">
                                {freq}
                              </span>
                            </div>
                          )
                        )}
                      </div>
                    </motion.div>
                  )}

                  {activeFeature === 'chat' && (
                    <motion.div
                      key="chat"
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -10 }}
                      transition={{ duration: 0.2 }}
                      className="space-y-4"
                    >
                      <div className="flex items-center justify-between border-b border-[#242424] pb-4">
                        <div className="flex items-center gap-2.5">
                          <MessageSquareText className="h-4 w-4 text-white" />
                          <span className="font-mono text-xs font-semibold text-white">
                            GLOBAL_CHAT_STREAM
                          </span>
                        </div>
                        <span className="inline-flex items-center gap-1.5 font-mono text-[11px] text-emerald-400">
                          <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                          1.284 ONLINE
                        </span>
                      </div>

                      <div className="space-y-3">
                        <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-3.5">
                          <div className="flex items-center gap-2 text-xs">
                            <span className="font-semibold text-white">
                              rafi_dev
                            </span>
                            <BadgeCheck className="h-3.5 w-3.5 text-red-500" />
                            <span className="font-mono text-[10px] text-[#71717A]">
                              412 jam dengar
                            </span>
                          </div>
                          <p className="mt-1.5 text-xs text-[#C0C0C0]">
                            Build Android Native {release.version} sudah rilis
                            dengan isolasi Equalizer terbaru.
                          </p>
                        </div>
                        <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-3.5">
                          <div className="flex items-center gap-2 text-xs">
                            <span className="font-semibold text-white">
                              nadia_audio
                            </span>
                            <span className="font-mono text-[10px] text-[#71717A]">
                              189 jam dengar
                            </span>
                          </div>
                          <p className="mt-1.5 text-xs text-[#C0C0C0]">
                            Mode Bass Boost di 60Hz kerasa bersih banget buat IEM.
                          </p>
                        </div>
                      </div>
                    </motion.div>
                  )}

                  {activeFeature === 'offline' && (
                    <motion.div
                      key="offline"
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -10 }}
                      transition={{ duration: 0.2 }}
                      className="space-y-4"
                    >
                      <div className="flex items-center justify-between border-b border-[#242424] pb-4">
                        <div className="flex items-center gap-2.5">
                          <WifiOff className="h-4 w-4 text-white" />
                          <span className="font-mono text-xs font-semibold text-white">
                            OFFLINE_VAULT_STORAGE
                          </span>
                        </div>
                        <span className="font-mono text-[11px] text-[#A1A1AA]">
                          TERENKRIPSI LOKAL
                        </span>
                      </div>

                      <div className="space-y-2.5">
                        {[
                          {
                            title: 'Nocturne in Silver',
                            size: '8.4 MB',
                            status: 'TERSIMPAN',
                          },
                          {
                            title: 'Monochrome Drift (24/7 Mix)',
                            size: '14.2 MB',
                            status: 'TERSIMPAN',
                          },
                          {
                            title: 'Nueva Acoustic Session #04',
                            size: '9.1 MB',
                            status: 'TERSIMPAN',
                          },
                        ].map((track) => (
                          <div
                            key={track.title}
                            className="flex items-center justify-between rounded-[2px] border border-[#242424] bg-[#161616] px-4 py-3 text-xs"
                          >
                            <span className="font-medium text-white">
                              {track.title}
                            </span>
                            <div className="flex items-center gap-3 font-mono text-[11px]">
                              <span className="text-[#71717A]">{track.size}</span>
                              <span className="inline-flex items-center gap-1 text-emerald-400">
                                <Check className="h-3 w-3" /> {track.status}
                              </span>
                            </div>
                          </div>
                        ))}
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Seksi 3 — 3 Mockup HP Android Perspektif 3D */}
      <section className="overflow-hidden border-b border-[#242424] py-24">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="mx-auto max-w-2xl text-center">
            <div className="mb-4 inline-flex items-center justify-center text-[#A1A1AA]">
              <ArrowDown className="h-5 w-5" />
            </div>
            <h2 className="text-3xl font-bold tracking-tight text-white sm:text-4xl">
              Dengarkan dari mana saja
            </h2>
            <p className="mt-3 text-sm text-[#A1A1AA] sm:text-base">
              Android Native, Mode Offline, dan Sinkronisasi Cloud Real-Time
            </p>
          </div>

          <div
            style={{ perspective: '1200px' }}
            className="mt-16 grid grid-cols-1 items-center gap-8 md:grid-cols-3"
          >
            {/* Kiri: Global Chat (rotateY 14deg) */}
            <div
              style={{ transform: 'rotateY(14deg)' }}
              className="mx-auto w-full max-w-[280px] rounded-xl border border-[#242424] bg-[#141414] p-4 shadow-2xl"
            >
              <div className="mb-3 flex items-center justify-between border-b border-[#242424] pb-2.5">
                <span className="font-mono text-[10px] text-[#A1A1AA]">
                  GLOBAL CHAT
                </span>
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              </div>
              <div className="space-y-3 text-xs">
                <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-2.5">
                  <div className="flex items-center gap-1.5 font-semibold text-white">
                    <span>rafi_dev</span>
                    <BadgeCheck className="h-3 w-3 text-red-500" />
                  </div>
                  <p className="mt-1 text-[11px] text-[#A1A1AA]">
                    Selamat datang di NueTify {release.version}.
                  </p>
                </div>
                <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-2.5">
                  <div className="font-semibold text-white">dimas_99</div>
                  <p className="mt-1 text-[11px] text-[#A1A1AA]">
                    Audio 24/7 jalan mulus di background!
                  </p>
                </div>
                <div className="rounded-[2px] border border-[#242424] bg-[#0E0E0E] px-2.5 py-2 font-mono text-[10px] text-[#71717A]">
                  Ketik pesan ke komunitas...
                </div>
              </div>
            </div>

            {/* Tengah: Now Playing + Equalizer (Tegak di depan) */}
            <div className="z-10 mx-auto w-full max-w-[300px] scale-105 rounded-xl border border-[#3F3F46] bg-[#161616] p-5 shadow-[0_24px_70px_rgba(0,0,0,0.9)]">
              <div className="mb-4 flex items-center justify-between border-b border-[#242424] pb-2.5">
                <span className="font-mono text-[10px] text-white">
                  NOW PLAYING
                </span>
                <span className="font-mono text-[10px] text-[#A1A1AA]">
                  ANDROID NATIVE
                </span>
              </div>
              <div className="flex h-28 items-center justify-center rounded-xl border border-[#242424] bg-[#0E0E0E]">
                <Headphones className="h-10 w-10 text-white" />
              </div>
              <div className="mt-4">
                <div className="text-sm font-bold text-white">
                  Silver Horizon
                </div>
                <div className="text-[11px] text-[#A1A1AA]">
                  NueTify Studio · 320 kbps
                </div>
              </div>
              <div className="mt-4 flex h-10 items-end gap-1.5">
                {[65, 90, 50, 78, 60].map((h, i) => (
                  <div
                    key={i}
                    style={{ height: `${h}%` }}
                    className="flex-1 bg-[#C0C0C0]"
                  />
                ))}
              </div>
            </div>

            {/* Kanan: Leaderboard Top 50 (rotateY -14deg) */}
            <div
              style={{ transform: 'rotateY(-14deg)' }}
              className="mx-auto w-full max-w-[280px] rounded-xl border border-[#242424] bg-[#141414] p-4 shadow-2xl"
            >
              <div className="mb-3 flex items-center justify-between border-b border-[#242424] pb-2.5">
                <span className="font-mono text-[10px] text-[#A1A1AA]">
                  LEADERBOARD TOP 50
                </span>
                <Trophy className="h-3.5 w-3.5 text-[#C0C0C0]" />
              </div>
              <div className="space-y-2 text-xs">
                {[
                  { rank: '01', name: 'rafi_dev', hrs: '412j' },
                  { rank: '02', name: 'salsa_k', hrs: '389j' },
                  { rank: '03', name: 'arya_m', hrs: '354j' },
                  { rank: '04', name: 'nadia_audio', hrs: '310j' },
                ].map((row) => (
                  <div
                    key={row.rank}
                    className="flex items-center justify-between rounded-[2px] border border-[#242424] bg-[#161616] px-3 py-2"
                  >
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-[10px] text-[#71717A]">
                        #{row.rank}
                      </span>
                      <span className="font-medium text-white">{row.name}</span>
                    </div>
                    <span className="font-mono text-[11px] text-[#C0C0C0]">
                      {row.hrs}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Seksi 4 — Alternating Zig-Zag Split Layouts (4 Baris 50:50) */}
      <section className="border-b border-[#242424] py-24">
        <div className="mx-auto max-w-6xl space-y-24 px-4 sm:px-6">
          {/* Baris 1: Teks Kiri, UI Card Kanan */}
          <motion.div
            initial={{ opacity: 0, y: 24 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true, amount: 0.25 }}
            transition={{ duration: 0.45 }}
            className="grid grid-cols-1 items-center gap-10 lg:grid-cols-2"
          >
            <div>
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                01 / EQUALIZER DSP
              </span>
              <h3 className="mt-3 text-2xl font-bold tracking-tight text-white sm:text-3xl">
                Equalizer presisi, terisolasi khusus NueTify.
              </h3>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Pilih preset akustik instan atau atur kontur 5-band secara
                langsung. Pemrosesan sinyal berjalan eksklusif di dalam sesi
                audio NueTify tanpa memengaruhi aplikasi lain.
              </p>
            </div>

            <div className="rounded-[2px] border border-[#242424] bg-[#141414] p-6">
              <div className="mb-4 flex flex-wrap gap-2">
                {(['Flat', 'Bass Boost', 'Vocal', 'Night', 'Custom'] as const).map(
                  (preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setEqPreset(preset)}
                      className={`rounded-[2px] border px-3 py-1.5 font-mono text-[11px] transition-colors ${
                        eqPreset === preset
                          ? 'border-white bg-white font-bold text-[#0E0E0E]'
                          : 'border-[#242424] bg-[#161616] text-[#A1A1AA] hover:text-white'
                      }`}
                    >
                      {preset}
                    </button>
                  )
                )}
              </div>
              <div className="flex h-36 items-end gap-3 rounded-[2px] border border-[#242424] bg-[#0E0E0E] p-4">
                {['60Hz', '230Hz', '910Hz', '3.6kHz', '14kHz'].map(
                  (band, idx) => (
                    <div
                      key={band}
                      className="flex flex-1 flex-col items-center gap-2"
                    >
                      <div className="flex h-20 w-full items-end bg-[#161616] p-1">
                        <div
                          style={{ height: `${eqHeights[eqPreset][idx]}%` }}
                          className="w-full bg-[#C0C0C0] transition-all duration-300"
                        />
                      </div>
                      <span className="font-mono text-[10px] text-[#71717A]">
                        {band}
                      </span>
                    </div>
                  )
                )}
              </div>
            </div>
          </motion.div>

          {/* Baris 2: UI Card Kiri, Teks Kanan */}
          <motion.div
            initial={{ opacity: 0, y: 24 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true, amount: 0.25 }}
            transition={{ duration: 0.45 }}
            className="grid grid-cols-1 items-center gap-10 lg:grid-cols-2"
          >
            <div className="order-2 rounded-[2px] border border-[#242424] bg-[#141414] p-6 lg:order-1">
              <div className="rounded-[2px] border border-[#242424] bg-[#161616] p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <div className="flex h-9 w-9 items-center justify-center rounded-full border border-[#242424] bg-[#0E0E0E] font-mono text-xs font-bold text-white">
                      RF
                    </div>
                    <div>
                      <div className="flex items-center gap-1.5 text-xs font-semibold text-white">
                        <span>rafi_dev</span>
                        <BadgeCheck className="h-3.5 w-3.5 text-red-500" />
                      </div>
                      <div className="font-mono text-[10px] text-[#71717A]">
                        1.420 putar · 412 jam dengar
                      </div>
                    </div>
                  </div>
                  <span className="inline-flex items-center gap-1 rounded-[2px] border border-[#242424] bg-[#0E0E0E] px-2 py-0.5 font-mono text-[10px] text-[#A1A1AA]">
                    <Pin className="h-2.5 w-2.5" /> PINNED
                  </span>
                </div>

                <p className="mt-3 text-xs leading-relaxed text-[#C0C0C0]">
                  Rilis Android Native {release.version} membawa optimasi
                  streaming 24/7 dan sinkronisasi jam dengar real-time.
                </p>

                <div className="mt-4 flex items-center gap-4 border-t border-[#242424] pt-3 font-mono text-[11px] text-[#71717A]">
                  <span className="inline-flex items-center gap-1 text-[#A1A1AA]">
                    <Reply className="h-3 w-3" /> Reply
                  </span>
                  <span className="inline-flex items-center gap-1 text-[#A1A1AA]">
                    <Pin className="h-3 w-3" /> Pin Pesan
                  </span>
                </div>
              </div>
            </div>

            <div className="order-1 lg:order-2">
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                02 / KOMUNITAS REAL-TIME
              </span>
              <h3 className="mt-3 text-2xl font-bold tracking-tight text-white sm:text-3xl">
                Diskusi real-time bersama komunitas.
              </h3>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Terhubung langsung di Global Chat dengan profil statistik
                pendengar, verifikasi centang merah developer, fitur balas pesan
                cepat, dan sematan pengumuman resmi.
              </p>
            </div>
          </motion.div>

          {/* Baris 3: Teks Kiri, UI Card Kanan */}
          <motion.div
            initial={{ opacity: 0, y: 24 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true, amount: 0.25 }}
            transition={{ duration: 0.45 }}
            className="grid grid-cols-1 items-center gap-10 lg:grid-cols-2"
          >
            <div>
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                03 / ANTI-CHEAT & MODERASI
              </span>
              <h3 className="mt-3 text-2xl font-bold tracking-tight text-white sm:text-3xl">
                Keamanan ketat &amp; integritas Leaderboard.
              </h3>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Setiap pemutaran diverifikasi minimal 30 detik secara nyata di
                perangkat sebelum dicatat ke Leaderboard Top 50, disertai filter
                kata terlarang otomatis di Global Chat.
              </p>
            </div>

            <div className="rounded-[2px] border border-[#242424] bg-[#141414] p-6">
              <div className="space-y-3">
                <div className="flex items-center justify-between rounded-[2px] border border-[#242424] bg-[#161616] px-4 py-3">
                  <div>
                    <div className="text-xs font-semibold text-white">
                      Validasi 30s Real Playback
                    </div>
                    <div className="font-mono text-[10px] text-[#71717A]">
                      Anti-skip &amp; speed-hack guard
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => setAntiCheatEnabled((v) => !v)}
                    aria-label="Toggle Validasi 30s Real Playback"
                    className={`flex h-5 w-9 items-center rounded-full p-0.5 transition-colors ${
                      antiCheatEnabled ? 'bg-emerald-500' : 'bg-[#2A2A2A]'
                    }`}
                  >
                    <span
                      className={`h-4 w-4 rounded-full bg-white transition-transform ${
                        antiCheatEnabled ? 'translate-x-4' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                <div className="flex items-center justify-between rounded-[2px] border border-[#242424] bg-[#161616] px-4 py-3">
                  <div>
                    <div className="text-xs font-semibold text-white">
                      Filter Kata Terlarang
                    </div>
                    <div className="font-mono text-[10px] text-[#71717A]">
                      Moderasi otomatis Global Chat
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => setFilterEnabled((v) => !v)}
                    aria-label="Toggle Filter Kata Terlarang"
                    className={`flex h-5 w-9 items-center rounded-full p-0.5 transition-colors ${
                      filterEnabled ? 'bg-emerald-500' : 'bg-[#2A2A2A]'
                    }`}
                  >
                    <span
                      className={`h-4 w-4 rounded-full bg-white transition-transform ${
                        filterEnabled ? 'translate-x-4' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>
              </div>
            </div>
          </motion.div>

          {/* Baris 4: UI Card Kiri, Teks Kanan */}
          <motion.div
            initial={{ opacity: 0, y: 24 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true, amount: 0.25 }}
            transition={{ duration: 0.45 }}
            className="grid grid-cols-1 items-center gap-10 lg:grid-cols-2"
          >
            <div className="order-2 rounded-[2px] border border-[#242424] bg-[#141414] p-6 font-mono text-xs lg:order-1">
              <div className="mb-3 flex items-center gap-2 border-b border-[#242424] pb-2.5 text-[11px] text-[#71717A]">
                <Terminal className="h-3.5 w-3.5" />
                <span>nuetify-updater</span>
              </div>
              <div className="space-y-2 text-[#C0C0C0]">
                <div>&gt; nuetify release --latest</div>
                <div className="text-emerald-400">
                  ✓ {release.version} · direct stream updater
                </div>
                <div className="text-[#71717A]">
                  package: android-native-arm64 · {release.fileSizeMb} MB
                </div>
              </div>
            </div>

            <div className="order-1 lg:order-2">
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                04 / DIRECT STREAM UPDATER
              </span>
              <h3 className="mt-3 text-2xl font-bold tracking-tight text-white sm:text-3xl">
                Update otomatis langsung di dalam aplikasi.
              </h3>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Tidak perlu mengunduh ulang secara manual dari browser. NueTify
                mendeteksi rilis terbaru secara otomatis dan memasang pembaruan
                APK langsung dari dalam aplikasi.
              </p>
            </div>
          </motion.div>
        </div>
      </section>

      {/* Seksi 5 — Arsitektur & Keamanan */}
      <section id="keamanan" className="border-b border-[#242424] py-24">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="flex flex-col items-start justify-between gap-10 md:flex-row md:items-center">
            <div className="max-w-xl">
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                KEAMANAN &amp; PRIVASI
              </span>
              <h2 className="mt-3 text-3xl font-bold tracking-tight text-white sm:text-4xl">
                Ringan. Aman sejak awal.
              </h2>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Dibangun tanpa pelacak pihak ketiga yang memberatkan baterai.
                Pelajari bagaimana PT Nueva Group melindungi data pendengar.
              </p>
              <Link
                href="/privacy"
                className="mt-5 inline-flex items-center gap-2 font-mono text-xs text-white underline decoration-[#3F3F46] underline-offset-4 transition-colors hover:decoration-white"
              >
                Baca Kebijakan Privasi <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            {/* Stempel Lingkaran Gelap Monokrom */}
            <div className="flex h-36 w-36 shrink-0 items-center justify-center rounded-full border border-[#242424] bg-[#141414] p-4 text-center">
              <div className="flex h-full w-full flex-col items-center justify-center rounded-full border border-dashed border-[#3F3F46] px-2">
                <ShieldCheck className="mb-1.5 h-5 w-5 text-[#C0C0C0]" />
                <span className="font-mono text-[9px] font-semibold leading-tight tracking-widest text-[#C0C0C0]">
                  ANDROID NATIVE · PT NUEVA GROUP
                </span>
              </div>
            </div>
          </div>

          {/* Grid 3 Kolom Bawah */}
          <div className="mt-16 grid grid-cols-1 gap-8 md:grid-cols-3">
            {[
              {
                icon: Smartphone,
                title: 'Android Native First',
                desc: 'Dikompilasi khusus untuk arsitektur Android dengan konsumsi RAM minimal dan AudioTrack latensi rendah.',
              },
              {
                icon: Lock,
                title: 'Cloud Real-Time Aman',
                desc: 'Sinkronisasi riwayat, leaderboard, dan Global Chat dilindungi enkripsi TLS serta validasi sesi ketat.',
              },
              {
                icon: Download,
                title: 'Auto-Update Tanpa Ribet',
                desc: 'Dapatkan rilis terbaru langsung dari endpoint resmi PT Nueva Group di dalam aplikasi.',
              },
            ].map((item) => {
              const Icon = item.icon;
              return (
                <div
                  key={item.title}
                  className="border-t border-[#242424] pt-6"
                >
                  <Icon className="h-4 w-4 text-[#C0C0C0]" />
                  <h3 className="mt-4 text-base font-semibold text-white">
                    {item.title}
                  </h3>
                  <p className="mt-2 text-xs leading-relaxed text-[#A1A1AA]">
                    {item.desc}
                  </p>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* Seksi 6 — FAQ Split 2 Kolom (35% Kiri Judul - 65% Kanan Accordion) */}
      <section id="faq" className="border-b border-[#242424] py-24">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="flex flex-col gap-12 lg:flex-row lg:gap-16">
            <div className="lg:w-[35%]">
              <span className="font-mono text-xs uppercase tracking-widest text-[#71717A]">
                PERTANYAAN UMUM
              </span>
              <h2 className="mt-3 text-3xl font-bold tracking-tight text-white">
                Informasi seputar NueTify Android.
              </h2>
              <p className="mt-4 text-sm leading-relaxed text-[#A1A1AA]">
                Jawaban ringkas mengenai arsitektur Android Native, pembaruan
                otomatis, equalizer, dan keamanan komunitas.
              </p>
            </div>

            <div className="divide-y divide-[#242424] border-y border-[#242424] lg:w-[65%]">
              {FAQ_ITEMS.map((item, idx) => {
                const isOpen = openFaq === idx;
                return (
                  <div key={item.q} className="py-5">
                    <button
                      type="button"
                      onClick={() => setOpenFaq(isOpen ? null : idx)}
                      className="flex w-full items-center justify-between gap-4 text-left"
                    >
                      <span className="text-sm font-semibold text-white sm:text-base">
                        {item.q}
                      </span>
                      <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-[2px] border border-[#242424] bg-[#141414] text-[#C0C0C0]">
                        {isOpen ? (
                          <Minus className="h-3.5 w-3.5" />
                        ) : (
                          <Plus className="h-3.5 w-3.5" />
                        )}
                      </span>
                    </button>
                    <AnimatePresence initial={false}>
                      {isOpen && (
                        <motion.div
                          initial={{ height: 0, opacity: 0 }}
                          animate={{ height: 'auto', opacity: 1 }}
                          exit={{ height: 0, opacity: 0 }}
                          transition={{ duration: 0.2 }}
                          className="overflow-hidden"
                        >
                          <p className="pt-3 text-xs leading-relaxed text-[#A1A1AA] sm:text-sm">
                            {item.a}
                          </p>
                        </motion.div>
                      )}
                    </AnimatePresence>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      </section>

      {/* Seksi 7 — Closing CTA di atas wireframe garis lengkung samar */}
      <section className="relative overflow-hidden border-b border-[#242424] py-28">
        <svg
          aria-hidden="true"
          viewBox="0 0 1200 400"
          fill="none"
          className="pointer-events-none absolute inset-0 h-full w-full opacity-20"
          preserveAspectRatio="none"
        >
          <path
            d="M0 320 C 320 120, 880 120, 1200 320"
            stroke="#52525B"
            strokeWidth="1"
          />
          <path
            d="M0 370 C 360 190, 840 190, 1200 370"
            stroke="#3F3F46"
            strokeWidth="1"
          />
          <path
            d="M0 260 C 300 60, 900 60, 1200 260"
            stroke="#27272A"
            strokeWidth="1"
          />
        </svg>

        <div className="relative mx-auto max-w-4xl px-4 text-center sm:px-6">
          <div className="mb-4 inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-3 py-1 font-mono text-[11px] text-[#A1A1AA]">
            <CheckCircle2 className="h-3.5 w-3.5 text-emerald-400" />
            SIAP DIUNDUH · {release.version}
          </div>
          <h2 className="text-4xl font-black tracking-tight text-white sm:text-5xl">
            Mulai dengarkan sekarang.
          </h2>
          <p className="mx-auto mt-4 max-w-xl text-sm text-[#A1A1AA] sm:text-base">
            Pasang NueTify Android Native di perangkat Anda dan nikmati audio
            24/7 dalam antarmuka gelap monokrom yang fokus.
          </p>

          <div className="mt-9 flex flex-wrap items-center justify-center gap-3">
            {release.maintenance ? (
              <span className="inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-6 py-3 font-mono text-xs text-[#C0C0C0]">
                <Wrench className="h-4 w-4" />
                Sedang Maintenance
              </span>
            ) : (
              <a
                href={release.downloadUrl}
                className="inline-flex items-center gap-2 rounded-[2px] bg-white px-6 py-3 text-xs font-bold tracking-wide text-[#0E0E0E] transition-colors hover:bg-[#E4E4E7]"
              >
                Unduh untuk Android ↓
              </a>
            )}
            <Link
              href="/privacy"
              className="inline-flex items-center gap-2 rounded-[2px] border border-[#242424] bg-[#141414] px-6 py-3 text-xs font-medium text-[#C0C0C0] transition-colors hover:border-[#3F3F46] hover:text-white"
            >
              Kebijakan Privasi
            </Link>
          </div>
        </div>
      </section>

      {/* Seksi 8 — Footer Minimalis */}
      <footer className="bg-[#0E0E0E] py-14">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="flex flex-col justify-between gap-10 md:flex-row">
            <div>
              <div className="flex items-center gap-2.5">
                <img
                  src={LOGO_URL}
                  alt="NueTify"
                  className="h-7 w-7 rounded-[2px] object-contain"
                />
                <span className="text-sm font-bold text-white">NueTify</span>
              </div>
              <p className="mt-3 text-xs text-[#71717A]">
                Dikembangkan oleh PT Nueva Group.
              </p>
              <span className="mt-4 inline-block rounded-[2px] border border-[#242424] bg-[#141414] px-2.5 py-1 font-mono text-[10px] tracking-widest text-[#C0C0C0]">
                ANDROID ONLY
              </span>
            </div>

            <div className="grid grid-cols-2 gap-12 text-xs">
              <div>
                <div className="font-mono text-[10px] uppercase tracking-widest text-[#71717A]">
                  Produk
                </div>
                <ul className="mt-3 space-y-2 text-[#A1A1AA]">
                  <li>
                    <a href="#preview" className="hover:text-white">
                      Preview
                    </a>
                  </li>
                  <li>
                    <a href="#fitur" className="hover:text-white">
                      Fitur
                    </a>
                  </li>
                  <li>
                    <a href="#keamanan" className="hover:text-white">
                      Keamanan
                    </a>
                  </li>
                  <li>
                    <a href="#faq" className="hover:text-white">
                      FAQ
                    </a>
                  </li>
                </ul>
              </div>

              <div>
                <div className="font-mono text-[10px] uppercase tracking-widest text-[#71717A]">
                  Legal
                </div>
                <ul className="mt-3 space-y-2 text-[#A1A1AA]">
                  <li>
                    <Link href="/privacy" className="hover:text-white">
                      Kebijakan Privasi
                    </Link>
                  </li>
                  <li>
                    <Link href="/terms" className="hover:text-white">
                      Syarat &amp; Ketentuan
                    </Link>
                  </li>
                </ul>
              </div>
            </div>
          </div>

          <div className="mt-12 flex flex-col items-start justify-between gap-3 border-t border-[#242424] pt-6 font-mono text-[11px] text-[#71717A] sm:flex-row sm:items-center">
            <span>
              © {new Date().getFullYear()} PT Nueva Group. Seluruh hak cipta
              dilindungi.
            </span>
            <span>NueTify Android Native · {release.version}</span>
          </div>
        </div>
      </footer>
    </div>
  );
}

export default WebLandingPage;

}
