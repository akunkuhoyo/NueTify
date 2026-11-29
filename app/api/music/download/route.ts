import { NextRequest, NextResponse } from 'next/server';

export const runtime = 'nodejs';
export const maxDuration = 60;

interface AudioCandidate {
  url: string;
  mimeType: string;
  bitrate: number;
  contentLength?: number;
}

function sanitizeFilename(name: string): string {
  return (
    name
      .replace(/[<>:"/\\|?*\x00-\x1F]/g, '')
      .replace(/\s+/g, ' ')
      .trim()
      .slice(0, 100) || 'NueTify-Track'
  );
}

async function extractViaInnertube(videoId: string): Promise<AudioCandidate | null> {
  const endpoint = ['https:', '', 'www.youtube.com', 'youtubei', 'v1', 'player'].join('/') + '?prettyPrint=false';
  const clients = [
    {
      clientName: 'ANDROID_VR',
      clientVersion: '1.60.19',
      androidSdkVersion: 32,
      userAgent: 'com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip',
    },
    {
      clientName: 'IOS',
      clientVersion: '19.45.4',
      deviceModel: 'iPhone16,2',
      userAgent: 'com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)',
    },
    {
      clientName: 'ANDROID',
      clientVersion: '19.45.38',
      androidSdkVersion: 34,
      userAgent: 'com.google.android.youtube/19.45.38 (Linux; U; Android 14) gzip',
    },
    {
      clientName: 'WEB_EMBEDDED_PLAYER',
      clientVersion: '1.20241120.01.00',
      userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
    },
  ];

  for (const c of clients) {
    try {
      const res = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'User-Agent': c.userAgent,
          Origin: ['https:', '', 'www.youtube.com'].join('/'),
        },
        body: JSON.stringify({
          videoId,
          context: {
            client: {
              clientName: c.clientName,
              clientVersion: c.clientVersion,
              ...(c.androidSdkVersion ? { androidSdkVersion: c.androidSdkVersion } : {}),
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
      if (!res.ok) continue;
      const data = await res.json();
      const formats: any[] = [
        ...(data?.streamingData?.adaptiveFormats || []),
        ...(data?.streamingData?.formats || []),
      ];
      const audioFormats = formats
        .filter((f) => typeof f?.url === 'string' && typeof f?.mimeType === 'string' && f.mimeType.startsWith('audio/'))
        .map((f) => ({
          url: f.url as string,
          mimeType: (f.mimeType as string).split(';')[0].trim(),
          bitrate: Number(f.bitrate || f.averageBitrate || 0),
          contentLength: f.contentLength ? Number(f.contentLength) : undefined,
        }));

      if (audioFormats.length === 0) continue;
      const mp4Formats = audioFormats
        .filter((f) => f.mimeType.includes('mp4'))
        .sort((a, b) => b.bitrate - a.bitrate);
      if (mp4Formats.length > 0) return mp4Formats[0];
      audioFormats.sort((a, b) => b.bitrate - a.bitrate);
      return audioFormats[0];
    } catch {
      continue;
    }
  }
  return null;
}

async function extractViaPiped(videoId: string): Promise<AudioCandidate | null> {
  const hosts = ['pipedapi.kavin.rocks', 'pipedapi.adminforge.de', 'api.piped.private.coffee'];
  for (const host of hosts) {
    try {
      const url = ['https:', '', host, 'streams', videoId].join('/');
      const res = await fetch(url, {
        headers: { 'User-Agent': 'NueTify/1.0' },
        signal: AbortSignal.timeout(7000),
      });
      if (!res.ok) continue;
      const data = await res.json();
      const streams: any[] = Array.isArray(data?.audioStreams) ? data.audioStreams : [];
      const valid = streams
        .filter((s) => typeof s?.url === 'string' && s.url.startsWith('http'))
        .map((s) => ({
          url: s.url as string,
          mimeType: typeof s.mimeType === 'string' ? s.mimeType.split(';')[0].trim() : 'audio/mp4',
          bitrate: Number(s.bitrate || 0),
          contentLength: s.contentLength ? Number(s.contentLength) : undefined,
        }));
      if (valid.length === 0) continue;
      const mp4 = valid.filter((s) => s.mimeType.includes('mp4') || s.mimeType.includes('m4a')).sort((a, b) => b.bitrate - a.bitrate);
      if (mp4.length > 0) return mp4[0];
      valid.sort((a, b) => b.bitrate - a.bitrate);
      return valid[0];
    } catch {
      continue;
    }
  }
  return null;
}

export async function GET(request: NextRequest) {
  const { searchParams } = new URL(request.url);
  const videoId = (searchParams.get('videoId') || '').trim();
  const title = searchParams.get('title') || '';
  const artist = searchParams.get('artist') || '';

  if (!/^[a-zA-Z0-9_-]{11}$/.test(videoId)) {
    return NextResponse.json({ error: 'Invalid videoId' }, { status: 400 });
  }

  const candidate = (await extractViaInnertube(videoId)) || (await extractViaPiped(videoId));
  if (!candidate) {
    return NextResponse.json(
      { error: 'Gagal mengekstrak stream audio untuk lagu ini. Coba lagi beberapa saat.' },
      { status: 502 }
    );
  }

  try {
    const upstreamHeaders: Record<string, string> = {
      'User-Agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36',
    };
    const range = request.headers.get('range');
    if (range) upstreamHeaders['Range'] = range;

    const audioRes = await fetch(candidate.url, {
      headers: upstreamHeaders,
      signal: AbortSignal.timeout(50000),
    });

    if (!audioRes.ok && audioRes.status !== 206) {
      return NextResponse.json({ error: 'Audio stream unavailable' }, { status: 502 });
    }

    const contentType = audioRes.headers.get('content-type') || candidate.mimeType || 'audio/mp4';
    const ext = contentType.includes('webm') ? 'webm' : 'm4a';
    const rawLabel = artist && title ? `${artist} - ${title}` : title || videoId;
    const filename = `${sanitizeFilename(rawLabel)}.${ext}`;

    const headers = new Headers();
    headers.set('Content-Type', contentType);
    headers.set('Content-Disposition', `attachment; filename="${filename}"`);
    headers.set('Accept-Ranges', 'bytes');
    headers.set('Cache-Control', 'no-store');
    const cl = audioRes.headers.get('content-length');
    if (cl) headers.set('Content-Length', cl);
    const cr = audioRes.headers.get('content-range');
    if (cr) headers.set('Content-Range', cr);

    return new NextResponse(audioRes.body, {
      status: audioRes.status,
      headers,
    });
  } catch (err: any) {
    return NextResponse.json(
      { error: err?.message || 'Gagal mengunduh stream audio' },
      { status: 500 }
    );
  }
}
