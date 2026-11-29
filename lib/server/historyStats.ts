export interface HistoryStats {
  totalSeconds: number;
  totalPlays: number;
}

export function calcHistoryStats(history: unknown): HistoryStats {
  if (!Array.isArray(history)) return { totalSeconds: 0, totalPlays: 0 };
  let totalSeconds = 0;
  let totalPlays = 0;
  for (const item of history as Array<Record<string, any>>) {
    const plays = Math.max(1, Number(item?.playCount ?? 1) || 1);
    totalPlays += plays;
    const rawDur = Number(
      item?.durationListenedSec ??
        item?.durationSec ??
        item?.track?.durationSec ??
        item?.track?.duration ??
        item?.duration ??
        210
    );
    const dur = Number.isFinite(rawDur) && rawDur > 0 ? Math.min(rawDur, 3600) : 210;
    totalSeconds += Math.round(plays * dur);
  }
  return { totalSeconds, totalPlays };
}

export function mergeListeningStats(
  leaderboardRow: { total_seconds?: number | null; total_plays?: number | null } | null | undefined,
  history: unknown,
  override?: { total_seconds?: number; total_plays?: number; totalSeconds?: number; totalPlays?: number } | null
): HistoryStats {
  const hist = calcHistoryStats(history);
  const lbSec = Math.max(0, Number(leaderboardRow?.total_seconds ?? 0) || 0);
  const lbPlays = Math.max(0, Number(leaderboardRow?.total_plays ?? 0) || 0);
  let totalSeconds = Math.max(lbSec, hist.totalSeconds);
  let totalPlays = Math.max(lbPlays, hist.totalPlays);

  if (override) {
    const ovSec = override.total_seconds ?? override.totalSeconds;
    const ovPlays = override.total_plays ?? override.totalPlays;
    if (typeof ovSec === 'number' && Number.isFinite(ovSec)) totalSeconds = Math.max(0, Math.round(ovSec));
    if (typeof ovPlays === 'number' && Number.isFinite(ovPlays)) totalPlays = Math.max(0, Math.round(ovPlays));
  }
  return { totalSeconds, totalPlays };
}
