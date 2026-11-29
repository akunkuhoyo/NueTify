import { NextRequest, NextResponse } from 'next/server';

export const runtime = 'nodejs';
export const maxDuration = 60;

interface AudioCandidate {
  url: string;
  mimeType: string;
  bitrate: number;
  userAgent: string;
  source: string;
  contentLength?: number;
}

const FALLBACK_USER_AGENT =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

function sanitizeFilename(name: string): string {
  return (
    name
      .replace(/[<>:"/\\|?*\x00-\x1F]/g, '')
      .replace(/\s+/g, ' ')
      .trim()
      .slice(0, 100) || 'NueTify-Track'
  );
}

interface InnertubeClientConfig {
  clientName: string;
  clientId: string;
  clientVersion: string;
  androidSdkVersion?: number;
  deviceMake?: string;
  deviceModel?: string;
  userAgent: string;
}

async function gatherInnertubeCandidates(videoId: string): Promise<AudioCandidate[]> {
  const endpoint = ['https:', '', 'www.youtube.com', 'youtubei', 'v1', 'player'].join('/') + '?prettyPrint=false';
  const clients: InnertubeClientConfig[] = [
    {
      clientName: 'ANDROID_VR',
      clientId: '28',
      clientVersion: '1.60.19',
      androidSdkVersion: 32,
      deviceMake: 'Oculus',
      deviceModel: 'Quest 3',
      userAgent:
        'com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip',
    },
    {
      clientName: 'ANDROID_MUSIC',
      clientId: '21',
      clientVersion: '7.27.52',
      androidSdkVersion: 34,
      userAgent: 'com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14) gzip',
    },
    {
      clientName: 'IOS',
      clientId: '5',
      clientVersion: '19.45.4',
      deviceModel: 'iPhone16,2',
      userAgent: 'com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)',
    },
    {
      clientName: 'ANDROID',
      clientId: '3',
      clientVersion: '19.45.38',
      androidSdkVersion: 34,
      userAgent: 'com.google.android.youtube/19.45.38 (Linux; U; Android 14) gzip',
    },
  ];

  const results = await Promise.allSettled(
    clients.map(async (c): Promise<AudioCandidate[]> => {
      const res = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'User-Agent': c.userAgent,
          'X-YouTube-Client-Name': c.clientId,
          'X-YouTube-Client-Version': c.clientVersion,
          Origin: ['https:', '', 'www.youtube.com'].join('/'),
        },
        body: JSON.stringify({
          videoId,
          context: {
            client: {
              clientName: c.clientName,
              clientVersion: c.clientVersion,
              ...(c.androidSdkVersion ? { androidSdkVersion: c.androidSdkVersion } : {}),
              ...(c.deviceMake ? { deviceMake: c.deviceMake } : {}),
              ...(c.deviceModel ? { deviceModel: c.deviceModel } : {}),
              hl: 'en',
              gl: 'US',
            },
          },
          contentCheckOk: true,
          racyCheckOk: true,
        }),
        signal: AbortSignal.timeout(8000),
      });

      if (!res.ok) return [];
      const data = await res.json();
      const formats: any[] = [
        ...(data?.streamingData?.adaptiveFormats || []),
        ...(data?.streamingData?.formats || []),
      ];

      const audioFormats = formats.filter(
        (f) => f?.url && typeof f?.mimeType === 'string' && f.mimeType.startsWith('audio/'),
      );
      if (audioFormats.length === 0) return [];

      audioFormats.sort((a, b) => {
        const aMp4 = String(a.mimeType).includes('mp4') ? 1 : 0;
        const bMp4 = String(b.mimeType).includes('mp4') ? 1 : 0;
        if (aMp4 !== bMp4) return bMp4 - aMp4;
        return Number(b.bitrate || 0) - Number(a.bitrate || 0);
      });

      return audioFormats.map((f) => ({
        url: String(f.url),
        mimeType: String(f.mimeType).split(';')[0].trim(),
        bitrate: Number(f.bitrate || 0),
        userAgent: c.userAgent,
        source: c.clientName,
        contentLength: f.contentLength ? Number(f.contentLength) : undefined,
      }));
    }),
  );

  const candidates: AudioCandidate[] = [];
  for (const r of results) {
    if (r.status === 'fulfilled' && r.value.length > 0) {
      candidates.push(...r.value);
    }
  }
  return candidates;
}

async function gatherInvidiousCandidates(videoId: string): Promise<AudioCandidate[]> {
  const hosts = ['inv.nadeko.net', 'invidious.nerdvpn.de', 'yewtu.be'];
  const results = await Promise.allSettled(
    hosts.map(async (host): Promise<AudioCandidate[]> => {
      const res = await fetch(`https://${host}/api/v1/videos/${encodeURIComponent(videoId)}`, {
        headers: { 'User-Agent': FALLBACK_USER_AGENT, Accept: 'application/json' },
        signal: AbortSignal.timeout(8000),
      });
      if (!res.ok) return [];
      const data = await res.json();
      const adaptive: any[] = Array.isArray(data?.adaptiveFormats) ? data.adaptiveFormats : [];
      const audioFormats = adaptive.filter(
        (f) => f?.url && typeof f?.type === 'string' && f.type.startsWith('audio/'),
      );
      audioFormats.sort((a, b) => {
        const aMp4 = String(a.type).includes('mp4') ? 1 : 0;
        const bMp4 = String(b.type).includes('mp4') ? 1 : 0;
        if (aMp4 !== bMp4) return bMp4 - aMp4;
        return Number(b.bitrate || 0) - Number(a.bitrate || 0);
      });
      return audioFormats.map((f) => ({
        url: String(f.url),
        mimeType: String(f.type).split(';')[0].trim(),
        bitrate: Number(f.bitrate || 0),
        userAgent: FALLBACK_USER_AGENT,
        source: `INVIDIOUS_${host}`,
        contentLength: f.clen ? Number(f.clen) : undefined,
      }));
    }),
  );

  const candidates: AudioCandidate[] = [];
  for (const r of results) {
    if (r.status === 'fulfilled' && r.value.length > 0) {
      candidates.push(...r.value);
    }
  }
  return candidates;
}

async function gatherPipedCandidates(videoId: string): Promise<AudioCandidate[]> {
  const hosts = ['pipedapi.kavin.rocks', 'pipedapi.adminforge.de', 'api.piped.private.coffee'];
  const results = await Promise.allSettled(
    hosts.map(async (host): Promise<AudioCandidate[]> => {
      const res = await fetch(`https://${host}/streams/${encodeURIComponent(videoId)}`, {
        headers: { 'User-Agent': FALLBACK_USER_AGENT, Accept: 'application/json' },
        signal: AbortSignal.timeout(8000),
      });
      if (!res.ok) return [];
      const data = await res.json();
      const audioStreams: any[] = Array.isArray(data?.audioStreams) ? data.audioStreams : [];
      const audioFormats = audioStreams.filter(
        (f) => f?.url && typeof f?.mimeType === 'string' && f.mimeType.startsWith('audio/'),
      );
      audioFormats.sort((a, b) => {
        const aMp4 = String(a.mimeType).includes('mp4') ? 1 : 0;
        const bMp4 = String(b.mimeType).includes('mp4') ? 1 : 0;
        if (aMp4 !== bMp4) return bMp4 - aMp4;
        return Number(b.bitrate || 0) - Number(a.bitrate || 0);
      });
      return audioFormats.map((f) => ({
        url: String(f.url),
        mimeType: String(f.mimeType).split(';')[0].trim(),
        bitrate: Number(f.bitrate || 0),
        userAgent: FALLBACK_USER_AGENT,
        source: `PIPED_${host}`,
        contentLength: f.contentLength ? Number(f.contentLength) : undefined,
      }));
    }),
  );

  const candidates: AudioCandidate[] = [];
  for (const r of results) {
    if (r.status === 'fulfilled' && r.value.length > 0) {
      candidates.push(...r.value);
    }
  }
  return candidates;
}

export async function GET(req: NextRequest) {
  const videoId = req.nextUrl.searchParams.get('videoId')?.trim();
  const title = req.nextUrl.searchParams.get('title')?.trim() || 'NueTify-Track';
  const artist = req.nextUrl.searchParams.get('artist')?.trim() || '';

  if (!videoId || !/^[a-zA-Z0-9_-]{6,20}$/.test(videoId)) {
    return NextResponse.json({ error: 'Invalid videoId' }, { status: 400 });
  }

  try {
    const errors: string[] = [];
    const innertubeCandidates = await gatherInnertubeCandidates(videoId);
    const fallbackCandidates =
      innertubeCandidates.length > 0
        ? []
        : [
            ...(await gatherInvidiousCandidates(videoId)),
            ...(await gatherPipedCandidates(videoId)),
          ];

    const tryCandidates = async (candidates: AudioCandidate[]): Promise<NextResponse | null> => {
      for (const candidate of candidates) {
        try {
          const audioRes = await fetch(candidate.url, {
            headers: {
              'User-Agent': candidate.userAgent,
              Accept: '*/*',
            },
            signal: AbortSignal.timeout(20000),
          });

          if (audioRes.status !== 200 && audioRes.status !== 206) {
            errors.push(`${candidate.source}:${audioRes.status}`);
            continue;
          }

          if (!audioRes.body) {
            errors.push(`${candidate.source}:EMPTY_BODY`);
            continue;
          }

          const ext = candidate.mimeType.includes('mp4')
            ? 'm4a'
            : candidate.mimeType.includes('webm')
              ? 'webm'
              : candidate.mimeType.includes('ogg')
                ? 'ogg'
                : 'm4a';

          const baseName = artist ? `${artist} - ${title}` : title;
          const filename = `${sanitizeFilename(baseName)}.${ext}`;

          const headers = new Headers();
          headers.set('Content-Type', candidate.mimeType || 'audio/mp4');
          headers.set('Content-Disposition', `attachment; filename="${filename}"`);
          const contentLen = audioRes.headers.get('content-length') || candidate.contentLength;
          if (contentLen) {
            headers.set('Content-Length', String(contentLen));
          }
          headers.set('Cache-Control', 'no-store');

          return new NextResponse(audioRes.body, {
            status: 200,
            headers,
          });
        } catch {
          errors.push(`${candidate.source}:FETCH_ERR`);
        }
      }
      return null;
    };

    const innertubeResponse = await tryCandidates(innertubeCandidates);
    if (innertubeResponse) return innertubeResponse;

    const extraCandidates =
      fallbackCandidates.length > 0
        ? fallbackCandidates
        : [
            ...(await gatherInvidiousCandidates(videoId)),
            ...(await gatherPipedCandidates(videoId)),
          ];

    const fallbackResponse = await tryCandidates(extraCandidates);
    if (fallbackResponse) return fallbackResponse;

    return NextResponse.json(
      { error: 'All audio stream candidates failed', details: errors },
      { status: 502 },
    );
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'Download failed';
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
