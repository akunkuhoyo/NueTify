'use client';

import React, { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import {
  motion,
  useMotionValue,
  useScroll,
  useSpring,
  useTransform,
} from 'motion/react';
import {
  ArrowDown,
  CheckCircle2,
  Download,
  Headphones,
  MessageSquareText,
  ShieldCheck,
  Sliders,
  Smartphone,
  Sparkles,
  Trophy,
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

const DIAGONAL_HATCH_CLASS =
  'bg-[repeating-linear-gradient(315deg,rgba(255,255,255,0.055)_0,rgba(255,255,255,0.055)_1px,transparent_0,transparent_50%)] bg-[length:10px_10px]';

type PreviewTabKey = 'audio' | 'equalizer' | 'chat' | 'offline';

const PREVIEW_TABS: {
  key: PreviewTabKey;
  label: string;
  badge: string;
  title: string;
  subtitle: string;
}[] = [
  {
    key: 'audio',
    label: 'Audio 24/7',
    badge: 'HI-RES STREAMING',
    title: 'Pemutar Audio Tanpa Henti',
    subtitle:
      'Nikmati streaming musik berkualitas tinggi dengan transisi mulus dan konsumsi daya baterai yang efisien di latar belakang.',
  },
  {
    key: 'equalizer',
    label: 'Equalizer',
    badge: '10-BAND DSP',
    title: 'Kustomisasi Suara Presisi',
    subtitle:
      'Atur frekuensi 31Hz hingga 16kHz secara real-time, lengkap dengan preset Bass Boost, Studio Vocal, dan Night Mode.',
  },
  {
    key: 'chat',
    label: 'Global Chat',
    badge: 'COMMUNITY SYNC',
    title: 'Diskusi Musik Real-Time',
    subtitle:
      'Terhubung dengan pendengar lain, bagikan lagu yang sedang diputar, dan ikuti sesi mendengarkan bersama langsung di aplikasi.',
  },
  {
    key: 'offline',
    label: 'Mode Offline',
    badge: 'LOCAL CACHE',
    title: 'Putar Kapan Saja Tanpa Sinyal',
    subtitle:
      'Simpan daftar putar favorit ke penyimpanan perangkat Android Anda dengan enkripsi lokal yang aman dan ringan.',
  },
];

const FEATURES = [
  {
    code: '01',
    icon: Headphones,
    title: 'Audio Lossless & Stabil',
    desc: 'Pipeline audio native Android yang dioptimalkan untuk latensi rendah dan kejernihan maksimal di perangkat apa pun.',
  },
  {
    code: '02',
    icon: Sliders,
    title: 'Equalizer 10-Band Native',
    desc: 'Kendali penuh atas spektrum suara dengan preset studio dan penyimpanan profil audio khusus perangkat Anda.',
  },
  {
    code: '03',
    icon: MessageSquareText,
    title: 'Global Chat Terintegrasi',
    desc: 'Berinteraksi secara langsung dengan komunitas pendengar NueTify tanpa meninggalkan layar pemutar musik.',
  },
  {
    code: '04',
    icon: WifiOff,
    title: 'Unduh & Putar Offline',
    desc: 'Akses koleksi lagu tersimpan secara instan saat berada di perjalanan atau area tanpa koneksi internet.',
  },
  {
    code: '05',
    icon: ShieldCheck,
    title: 'Ringan & Privasi Terjaga',
    desc: 'Tanpa pelacakan iklan invasif. Ukuran APK ringkas dan berjalan mulus mulai dari Android 8.0 Oreo ke atas.',
  },
  {
    code: '06',
    icon: Trophy,
    title: 'Pencapaian Pendengar',
    desc: 'Catat statistik jam mendengarkan dan buka lencana eksklusif komunitas seiring aktivitas musik harian Anda.',
  },
];

const INSTALL_STEPS = [
  {
    step: '01',
    title: 'Unduh Berkas APK Resmi',
    desc: 'Klik tombol unduh untuk mendapatkan berkas installer Android (.apk) versi terbaru langsung dari server resmi NueTify.',
  },
  {
    step: '02',
    title: 'Izinkan Sumber Tidak Dikenal',
    desc: 'Saat diminta oleh sistem Android, aktifkan izin instalasi aplikasi dari browser atau pengelola berkas Anda.',
  },
  {
    step: '03',
    title: 'Pasang & Mulai Mendengarkan',
    desc: 'Ketuk Pasang, buka aplikasi NueTify, dan nikmati pengalaman audio native 24/7 di smartphone Android Anda.',
  },
];

function ExtrudedLogoWord({ text }: { text: string }) {
  const letters = text.split('');
  return (
    <span
      className="inline-flex flex-wrap items-baseline select-none"
      aria-label={text}
    >
      {letters.map((char, idx) => (
        <motion.span
          key={`${char}-${idx}`}
          initial={{ opacity: 0, y: 24, rotateX: -35 }}
          animate={{ opacity: 1, y: 0, rotateX: 0 }}
          transition={{
            duration: 0.55,
            delay: 0.06 * idx,
            ease: [0.22, 1, 0.36, 1],
          }}
          whileHover={{ y: -6, scale: 1.04 }}
          className="inline-block font-black tracking-tight text-white transition-transform"
          style={{
            textShadow:
              '0 1px 0 rgba(192,192,192,0.38), 0 2px 0 rgba(192,192,192,0.28), 0 4px 0 rgba(192,192,192,0.18), 0 10px 26px rgba(0,0,0,0.85)',
          }}
        >
          {char}
        </motion.span>
      ))}
    </span>
  );
}

export default function WebLandingPage() {
  const [release, setRelease] = useState<AppReleaseData>({
    maintenance: false,
    version: 'v1.0.0',
    downloadUrl: '#',
    fileSizeMb: '—',
  });
  const [activeTab, setActiveTab] = useState<PreviewTabKey>('audio');

  const { scrollYProgress } = useScroll();
  const scaleX = useSpring(scrollYProgress, {
    stiffness: 180,
    damping: 28,
    restDelta: 0.001,
  });

  const previewRef = useRef<HTMLDivElement | null>(null);
  const mouseX = useMotionValue(0);
  const mouseY = useMotionValue(0);
  const springRotateX = useSpring(useTransform(mouseY, [-0.5, 0.5], [7, -7]), {
    stiffness: 160,
    damping: 22,
  });
  const springRotateY = useSpring(useTransform(mouseX, [-0.5, 0.5], [-8, 8]), {
    stiffness: 160,
    damping: 22,
  });

  useEffect(() => {
    let active = true;
    fetch('/api/app-release', { cache: 'no-store' })
      .then((res) => (res.ok ? res.json() : null))
      .then((data: AppReleaseData | null) => {
        if (active && data) {
          setRelease(data);
        }
      })
      .catch(() => {
        // Pertahankan nilai bawaan bila gagal memuat
      });
    return () => {
      active = false;
    };
  }, []);

  const formattedSize =
    typeof release.fileSizeMb === 'number'
      ? `${release.fileSizeMb} MB`
      : String(release.fileSizeMb).includes('MB')
      ? String(release.fileSizeMb)
      : `${release.fileSizeMb} MB`;

  const activePreview =
    PREVIEW_TABS.find((t) => t.key === activeTab) ?? PREVIEW_TABS[0];

  const handlePreviewMouseMove = (e: React.MouseEvent<HTMLDivElement>) => {
    if (!previewRef.current) return;
    const rect = previewRef.current.getBoundingClientRect();
    const x = (e.clientX - rect.left) / rect.width - 0.5;
    const y = (e.clientY - rect.top) / rect.height - 0.5;
    mouseX.set(x);
    mouseY.set(y);
  };

  const handlePreviewMouseLeave = () => {
    mouseX.set(0);
    mouseY.set(0);
  };

  return (
    <div className="min-h-screen bg-[#0A0A0B] text-white selection:bg-[#E5E5E5] selection:text-black">
      {/* Scroll Progress Bar */}
      <motion.div
        style={{ scaleX }}
        className="fixed top-0 left-0 right-0 z-50 h-[2px] origin-left bg-[#C0C0C0]"
      />

      {/* Top Navigation */}
      <header className="sticky top-0 z-40 border-b border-white/10 bg-[#0A0A0B]/90 backdrop-blur-md">
        <div className="mx-auto flex max-w-[1400px] items-center justify-between border-x border-white/10 px-6 sm:px-10 py-4">
          <div className="flex items-center gap-3">
            <img
              src={LOGO_URL}
              alt="Logo NueTify"
              className="h-9 w-9 rounded-xl border border-white/15 bg-[#121212] object-cover"
            />
            <div className="flex flex-col text-left">
              <span className="text-base font-bold tracking-tight text-white">
                NueTify
              </span>
              <span className="font-mono text-[10px] uppercase tracking-[0.2em] text-[#C0C0C0]">
                Android Native
              </span>
            </div>
          </div>

          <nav className="flex items-center gap-6">
            <a
              href="#preview"
              className="hidden sm:inline-block text-sm text-zinc-400 transition-colors hover:text-white"
            >
              Pratinjau
            </a>
            <a
              href="#features"
              className="hidden sm:inline-block text-sm text-zinc-400 transition-colors hover:text-white"
            >
              Fitur
            </a>
            <a
              href="#install"
              className="hidden sm:inline-block text-sm text-zinc-400 transition-colors hover:text-white"
            >
              Instalasi
            </a>
            {release.maintenance ? (
              <span className="inline-flex items-center gap-2 rounded-lg border border-white/15 bg-[#141416] px-4 py-2 text-xs font-mono text-[#C0C0C0]">
                <Wrench className="h-3.5 w-3.5" />
                Maintenance
              </span>
            ) : (
              <a
                href={release.downloadUrl}
                className="inline-flex items-center gap-2 rounded-lg bg-[#E5E5E5] px-4 py-2 text-xs font-semibold text-black transition-colors hover:bg-white"
              >
                <Download className="h-3.5 w-3.5" />
                Unduh APK
              </a>
            )}
          </nav>
        </div>
      </header>

      {/* Main Split Container */}
      <main className="mx-auto max-w-[1400px] border-x border-white/10">
        {/* Maintenance Banner if active */}
        {release.maintenance && (
          <div className="border-b border-white/10 bg-[#141416] px-6 sm:px-10 py-4 text-left">
            <div className="flex items-center gap-3 text-sm text-[#C0C0C0]">
              <Wrench className="h-4 w-4 shrink-0 text-[#C0C0C0]" />
              <span>
                Server unduhan sedang dalam pemeliharaan terjadwal. Tautan APK akan segera kembali aktif.
              </span>
            </div>
          </div>
        )}

        {/* HERO SECTION */}
        <section className="relative overflow-hidden border-b border-white/10 grid lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-white/10">
          {/* Subtle Silver Radial Glow */}
          <div
            aria-hidden="true"
            className="pointer-events-none absolute -top-24 -left-24 h-96 w-96 rounded-full bg-[#C0C0C0]/10 blur-3xl"
          />

          {/* Hero Left */}
          <div className="relative lg:col-span-7 px-6 sm:px-10 py-14 sm:py-20 text-left flex flex-col justify-center">
            <motion.div
              initial={{ opacity: 0, y: 12 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.45 }}
              className="mb-6 inline-flex w-fit items-center gap-2 rounded-full border border-white/15 bg-[#121212] px-3.5 py-1.5 font-mono text-xs tracking-wider text-[#C0C0C0]"
            >
              <Smartphone className="h-3.5 w-3.5 text-[#C0C0C0]" />
              <span>ANDROID NATIVE ONLY · {release.version}</span>
            </motion.div>

            <h1 className="text-5xl sm:text-7xl lg:text-[5.25rem] font-black leading-[0.95] tracking-tight text-white">
              <ExtrudedLogoWord text="NueTify" />
            </h1>

            <motion.p
              initial={{ opacity: 0, y: 14 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.5, delay: 0.15 }}
              className="mt-6 max-w-xl text-base sm:text-lg leading-relaxed text-zinc-400 text-left"
            >
              Platform pemutar musik native Android dengan kualitas audio studio 24/7, equalizer 10-band presisi, ruang obrolan komunitas global, dan dukungan pemutaran offline yang ringan.
            </motion.p>

            <motion.div
              initial={{ opacity: 0, y: 14 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.5, delay: 0.25 }}
              className="mt-9 flex flex-wrap items-center gap-4"
            >
              {release.maintenance ? (
                <button
                  type="button"
                  disabled
                  className="inline-flex cursor-not-allowed items-center gap-2.5 rounded-xl border border-white/15 bg-[#141416] px-6 py-3.5 text-sm font-semibold text-[#C0C0C0]"
                >
                  <Wrench className="h-4 w-4" />
                  Sedang Maintenance
                </button>
              ) : (
                <a
                  href={release.downloadUrl}
                  className="inline-flex items-center gap-2.5 rounded-xl bg-[#E5E5E5] px-6 py-3.5 text-sm font-semibold text-black transition-colors hover:bg-white"
                >
                  <Download className="h-4 w-4" />
                  Unduh untuk Android
                </a>
              )}

              <a
                href="#features"
                className="inline-flex items-center gap-2 rounded-xl border border-white/15 bg-[#121212] px-6 py-3.5 text-sm font-medium text-white transition-colors hover:bg-[#141416] hover:border-white/25"
              >
                Jelajahi Fitur
                <ArrowDown className="h-4 w-4 text-[#C0C0C0]" />
              </a>
            </motion.div>
          </div>

          {/* Hero Right */}
          <div
            className={`lg:col-span-5 px-6 sm:px-10 py-10 sm:py-20 flex flex-col justify-between gap-6 ${DIAGONAL_HATCH_CLASS}`}
          >
            <div className="flex items-center justify-between text-left">
              <span className="font-mono text-xs uppercase tracking-[0.2em] text-[#C0C0C0]">
                Live Release Feed
              </span>
              <span className="inline-flex items-center gap-1.5 font-mono text-xs text-[#C0C0C0]">
                <span className="h-2 w-2 rounded-full bg-[#C0C0C0]" />
                {release.maintenance ? 'MAINTENANCE' : 'ONLINE'}
              </span>
            </div>

            <motion.div
              initial={{ opacity: 0, y: 18 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.55, delay: 0.2 }}
              className="bg-[#121212] border border-white/10 rounded-2xl p-6 text-left"
            >
              <div className="mb-5 flex items-center justify-between border-b border-white/10 pb-4">
                <div className="flex items-center gap-3">
                  <img
                    src={LOGO_URL}
                    alt="NueTify APK"
                    className="h-10 w-10 rounded-xl border border-white/10 object-cover"
                  />
                  <div>
                    <p className="text-sm font-semibold text-white">
                      NueTify Android Build
                    </p>
                    <p className="font-mono text-xs text-[#C0C0C0]">
                      com.nuevagroup.nuetify
                    </p>
                  </div>
                </div>
                <Sparkles className="h-4 w-4 text-[#C0C0C0]" />
              </div>

              <div className="space-y-3.5 text-sm">
                <div className="flex items-center justify-between border-b border-white/5 pb-2.5">
                  <span className="text-zinc-400">Platform</span>
                  <span className="font-mono text-white">Android 8.0+ Only</span>
                </div>
                <div className="flex items-center justify-between border-b border-white/5 pb-2.5">
                  <span className="text-zinc-400">Versi Terbaru</span>
                  <span className="font-mono text-[#C0C0C0]">
                    {release.version}
                  </span>
                </div>
                <div className="flex items-center justify-between border-b border-white/5 pb-2.5">
                  <span className="text-zinc-400">Ukuran APK</span>
                  <span className="font-mono text-white">{formattedSize}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-zinc-400">Pengembang</span>
                  <span className="font-mono text-white">PT Nueva Group</span>
                </div>
              </div>
            </motion.div>

            <p className="font-mono text-xs text-[#C0C0C0] text-left">
              Tautan unduhan otomatis diperbarui setiap rilis baru.
            </p>
          </div>
        </section>

        {/* INTERACTIVE 3D STUDIO PREVIEW */}
        <section
          id="preview"
          className="border-b border-white/10 grid lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-white/10"
        >
          {/* Left Column: Title + 4 Vertical Tab Buttons */}
          <div className="lg:col-span-4 p-6 sm:p-10 text-left flex flex-col justify-between gap-8">
            <div>
              <span className="font-mono text-xs uppercase tracking-[0.2em] text-[#C0C0C0]">
                01 / Interactive Preview
              </span>
              <h2 className="mt-3 text-2xl sm:text-3xl font-bold tracking-tight text-white">
                Studio Audio dalam Genggaman
              </h2>
              <p className="mt-3 text-sm leading-relaxed text-zinc-400">
                Pilih modul di bawah untuk melihat pratinjau interaktif antarmuka aplikasi Android NueTify.
              </p>
            </div>

            <div className="flex flex-col gap-2">
              {PREVIEW_TABS.map((tab) => {
                const isActive = activeTab === tab.key;
                return (
                  <button
                    key={tab.key}
                    type="button"
                    onClick={() => setActiveTab(tab.key)}
                    className={`flex items-center justify-between rounded-xl px-4 py-3.5 text-left text-sm font-medium transition-all ${
                      isActive
                        ? 'bg-[#E5E5E5] text-black font-semibold'
                        : 'border border-white/10 bg-[#121212] text-zinc-300 hover:bg-[#141416] hover:text-white'
                    }`}
                  >
                    <span>{tab.label}</span>
                    <span
                      className={`font-mono text-[11px] ${
                        isActive ? 'text-black/70' : 'text-[#C0C0C0]'
                      }`}
                    >
                      {tab.badge}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Right Column: Interactive 3D Window Preview */}
          <div
            className={`lg:col-span-8 p-6 sm:p-10 flex items-center justify-center ${DIAGONAL_HATCH_CLASS}`}
            onMouseMove={handlePreviewMouseMove}
            onMouseLeave={handlePreviewMouseLeave}
            ref={previewRef}
            style={{ perspective: 1200 }}
          >
            <motion.div
              style={{
                rotateX: springRotateX,
                rotateY: springRotateY,
                transformStyle: 'preserve-3d',
              }}
              className="w-full rounded-2xl border border-white/15 bg-[#121212] p-6 sm:p-8 shadow-2xl text-left"
            >
              {/* Window Top Chrome */}
              <div className="flex items-center justify-between border-b border-white/10 pb-4">
                <div className="flex items-center gap-2">
                  <span className="h-2.5 w-2.5 rounded-full bg-white/30" />
                  <span className="h-2.5 w-2.5 rounded-full bg-white/20" />
                  <span className="h-2.5 w-2.5 rounded-full bg-white/10" />
                </div>
                <span className="font-mono text-xs text-[#C0C0C0]">
                  NUETIFY STUDIO · {activePreview.badge}
                </span>
              </div>

              {/* Active Module Info */}
              <div className="mt-6">
                <h3 className="text-xl sm:text-2xl font-bold text-white">
                  {activePreview.title}
                </h3>
                <p className="mt-2 text-sm leading-relaxed text-zinc-400">
                  {activePreview.subtitle}
                </p>
              </div>

              {/* Tab-specific UI Mockup */}
              <div className="mt-6 rounded-xl border border-white/10 bg-[#141416] p-5">
                {activeTab === 'audio' && (
                  <div className="space-y-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="font-mono text-xs text-[#C0C0C0]">
                          NOW PLAYING · 24-BIT / 96KHZ
                        </p>
                        <p className="mt-1 text-base font-semibold text-white">
                          Midnight Monochrome (Studio Mix)
                        </p>
                        <p className="text-xs text-zinc-400">
                          Nueva Collective · Album Session 04
                        </p>
                      </div>
                      <span className="rounded-lg border border-white/15 bg-[#0A0A0B] px-3 py-1 font-mono text-xs text-[#C0C0C0]">
                        LOSSLESS
                      </span>
                    </div>
                    <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/10">
                      <div className="h-full w-2/3 rounded-full bg-[#C0C0C0]" />
                    </div>
                    <div className="flex items-center justify-between font-mono text-xs text-zinc-400">
                      <span>02:14</span>
                      <span>03:42</span>
                    </div>
                  </div>
                )}

                {activeTab === 'equalizer' && (
                  <div className="space-y-4">
                    <div className="flex items-center justify-between">
                      <span className="font-mono text-xs text-[#C0C0C0]">
                        PRESET: SILVER STUDIO
                      </span>
                      <span className="font-mono text-xs text-white">
                        +4.5 dB
                      </span>
                    </div>
                    <div className="grid grid-cols-5 gap-3 pt-2">
                      {[
                        { freq: '60Hz', h: '70%' },
                        { freq: '230Hz', h: '55%' },
                        { freq: '910Hz', h: '65%' },
                        { freq: '3.6kHz', h: '80%' },
                        { freq: '14kHz', h: '75%' },
                      ].map((band) => (
                        <div key={band.freq} className="flex flex-col items-start gap-2">
                          <div className="flex h-24 w-full items-end rounded-lg border border-white/10 bg-[#0A0A0B] p-1.5">
                            <div
                              className="w-full rounded bg-[#C0C0C0]"
                              style={{ height: band.h }}
                            />
                          </div>
                          <span className="font-mono text-[10px] text-zinc-400">
                            {band.freq}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                {activeTab === 'chat' && (
                  <div className="space-y-3">
                    <div className="flex items-center justify-between border-b border-white/10 pb-2.5">
                      <span className="font-mono text-xs text-[#C0C0C0]">
                        #GLOBAL-LISTENING-ROOM
                      </span>
                      <span className="font-mono text-xs text-zinc-400">
                        1,248 ONLINE
                      </span>
                    </div>
                    <div className="space-y-2.5 text-sm">
                      <div className="rounded-lg bg-[#0A0A0B] p-3 border border-white/5">
                        <span className="font-mono text-xs text-[#C0C0C0]">
                          @arief_id
                        </span>
                        <p className="mt-1 text-zinc-300">
                          Preset Silver Studio bikin vokal terdengar jernih sekali di IEM.
                        </p>
                      </div>
                      <div className="rounded-lg bg-[#0A0A0B] p-3 border border-white/5">
                        <span className="font-mono text-xs text-[#C0C0C0]">
                          @nadia_audio
                        </span>
                        <p className="mt-1 text-zinc-300">
                          Baru update ke {release.version}, transisi antar lagu makin halus!
                        </p>
                      </div>
                    </div>
                  </div>
                )}

                {activeTab === 'offline' && (
                  <div className="space-y-3">
                    <div className="flex items-center justify-between border-b border-white/10 pb-2.5">
                      <span className="font-mono text-xs text-[#C0C0C0]">
                        PENYIMPANAN LOKAL TERENKRIPSI
                      </span>
                      <span className="font-mono text-xs text-white">
                        SIAP OFFLINE
                      </span>
                    </div>
                    {[
                      { name: 'Late Night Monochrome', size: '42.8 MB' },
                      { name: 'Acoustic Sessions Vol. 2', size: '68.4 MB' },
                    ].map((item) => (
                      <div
                        key={item.name}
                        className="flex items-center justify-between rounded-lg border border-white/5 bg-[#0A0A0B] px-3.5 py-2.5"
                      >
                        <div className="flex items-center gap-2.5">
                          <CheckCircle2 className="h-4 w-4 text-[#C0C0C0]" />
                          <span className="text-sm text-white">{item.name}</span>
                        </div>
                        <span className="font-mono text-xs text-[#C0C0C0]">
                          {item.size}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </motion.div>
          </div>
        </section>

        {/* CORE CAPABILITIES / FITUR */}
        <section
          id="features"
          className="border-b border-white/10 grid lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-white/10"
        >
          {/* Left Column */}
          <div className="lg:col-span-4 p-6 sm:p-10 text-left">
            <span className="font-mono text-xs uppercase tracking-[0.2em] text-[#C0C0C0]">
              02 / Core Capabilities
            </span>
            <h2 className="mt-3 text-2xl sm:text-3xl font-bold tracking-tight text-white">
              Dirancang Khusus untuk Android
            </h2>
            <p className="mt-3 text-sm leading-relaxed text-zinc-400">
              Setiap komponen NueTify dibangun secara native untuk menghadirkan performa audio yang stabil, hemat baterai, dan bebas gangguan.
            </p>
          </div>

          {/* Right Column: 2-Column Grid with Thin Border Lines */}
          <div className="lg:col-span-8">
            <div className="grid sm:grid-cols-2 gap-px bg-white/10">
              {FEATURES.map((feature, idx) => {
                const Icon = feature.icon;
                return (
                  <motion.div
                    key={feature.code}
                    initial={{ opacity: 0, y: 16 }}
                    whileInView={{ opacity: 1, y: 0 }}
                    viewport={{ once: true, amount: 0.2 }}
                    transition={{ duration: 0.4, delay: idx * 0.05 }}
                    className="bg-[#0A0A0B] p-6 sm:p-8 text-left flex flex-col justify-between gap-6"
                  >
                    <div className="flex items-center justify-between">
                      <div className="inline-flex h-10 w-10 items-center justify-center rounded-xl border border-white/10 bg-[#121212]">
                        <Icon className="h-5 w-5 text-[#C0C0C0]" />
                      </div>
                      <span className="font-mono text-xs text-[#C0C0C0]">
                        {feature.code}
                      </span>
                    </div>
                    <div>
                      <h3 className="text-base font-semibold text-white">
                        {feature.title}
                      </h3>
                      <p className="mt-2 text-sm leading-relaxed text-zinc-400">
                        {feature.desc}
                      </p>
                    </div>
                  </motion.div>
                );
              })}
            </div>
          </div>
        </section>

        {/* 3-STEP ANDROID INSTALLATION */}
        <section
          id="install"
          className="border-b border-white/10 grid lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-white/10"
        >
          {/* Left Column */}
          <div className="lg:col-span-4 p-6 sm:p-10 text-left">
            <span className="font-mono text-xs uppercase tracking-[0.2em] text-[#C0C0C0]">
              03 / Installation
            </span>
            <h2 className="mt-3 text-2xl sm:text-3xl font-bold tracking-tight text-white">
              Tiga Langkah Cepat Pemasangan
            </h2>
            <p className="mt-3 text-sm leading-relaxed text-zinc-400">
              Pasang langsung berkas APK resmi tanpa perantara toko aplikasi pihak ketiga.
            </p>
          </div>

          {/* Right Column */}
          <div className="lg:col-span-8 divide-y divide-white/10">
            {INSTALL_STEPS.map((item, idx) => (
              <motion.div
                key={item.step}
                initial={{ opacity: 0, x: 16 }}
                whileInView={{ opacity: 1, x: 0 }}
                viewport={{ once: true, amount: 0.2 }}
                transition={{ duration: 0.4, delay: idx * 0.08 }}
                className="flex flex-col sm:flex-row sm:items-center gap-4 sm:gap-8 p-6 sm:p-8 text-left bg-[#0A0A0B]"
              >
                <span className="font-mono text-2xl font-bold text-[#C0C0C0] shrink-0">
                  {item.step}
                </span>
                <div>
                  <h3 className="text-base font-semibold text-white">
                    {item.title}
                  </h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-zinc-400">
                    {item.desc}
                  </p>
                </div>
              </motion.div>
            ))}
          </div>
        </section>

        {/* CLOSING CTA */}
        <section className="border-b border-white/10 grid lg:grid-cols-12 items-center gap-6 px-6 sm:px-10 py-14 sm:py-20 bg-[#121212]">
          <div className="lg:col-span-7 text-left">
            <span className="font-mono text-xs uppercase tracking-[0.2em] text-[#C0C0C0]">
              SIAP MENDENGARKAN?
            </span>
            <h2 className="mt-3 text-3xl sm:text-4xl font-bold tracking-tight text-white">
              Bawa Pengalaman Audio Studio ke Android Anda.
            </h2>
            <p className="mt-3 max-w-xl text-sm sm:text-base text-zinc-400">
              Unduh versi terbaru sekarang dan nikmati pemutaran musik 24/7 tanpa batas dengan tampilan monokrom yang elegan.
            </p>
          </div>

          <div className="lg:col-span-5 flex lg:justify-end">
            {release.maintenance ? (
              <button
                type="button"
                disabled
                className="inline-flex cursor-not-allowed items-center gap-3 rounded-xl border border-white/15 bg-[#141416] px-7 py-4 text-sm font-semibold text-[#C0C0C0]"
              >
                <Wrench className="h-4 w-4" />
                Unduhan Maintenance
              </button>
            ) : (
              <a
                href={release.downloadUrl}
                className="inline-flex items-center gap-3 rounded-xl bg-[#E5E5E5] px-7 py-4 text-sm font-semibold text-black transition-colors hover:bg-white"
              >
                <Download className="h-4 w-4" />
                Unduh NueTify {release.version}
              </a>
            )}
          </div>
        </section>
      </main>

      {/* FOOTER */}
      <footer className="mx-auto max-w-[1400px] border-x border-white/10 px-6 sm:px-10 py-8">
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 text-sm text-zinc-400">
          <p className="text-left font-mono text-xs text-[#C0C0C0]">
            © PT Nueva Group · NueTify (Android Only)
          </p>
          <div className="flex items-center gap-6 text-xs">
            <Link
              href="/privacy"
              className="transition-colors hover:text-white"
            >
              Kebijakan Privasi
            </Link>
            <Link href="/terms" className="transition-colors hover:text-white">
              Syarat &amp; Ketentuan
            </Link>
          </div>
        </div>
      </footer>
    </div>
  );
}
