type PunchRow = { date?: unknown; checkInTime?: unknown; checkOutTime?: unknown; workingHours?: unknown };

/** Keep equal to WorkSessionRules.MAX_OVERNIGHT_HOURS on the server. */
export const MAX_OVERNIGHT_HOURS = 16;

/** The punch the employee is still working on; older open punches need an attendance correction. */
export function findOpenPunch<T extends PunchRow>(rows: T[], today: string, now = Date.now()): T | undefined {
  return rows.find(row => {
    if (!row.checkInTime || row.checkOutTime || row.workingHours != null) return false;
    const started = new Date(String(row.checkInTime)).getTime();
    return String(row.date || "") === today || (started <= now && now - started < MAX_OVERNIGHT_HOURS * 3_600_000);
  });
}

export function logoutWarning(punchedIn: boolean, timerRunning: boolean): string | null {
  if (punchedIn) return "You are still punched in. Logging out does not punch you out.\n\nLog out anyway?";
  if (timerRunning) return "Your work timer is still running. Logging out does not sign you off.\n\nLog out anyway?";
  return null;
}
