export type PunchLocation = { latitude: number; longitude: number; accuracy: number };

/**
 * Reads the device location for a Work From Office punch-in. Desktop browsers often give a rough
 * Wi-Fi estimate first, so it watches for up to 20 seconds and keeps the most accurate reading.
 * The server decides; this only collects the reading.
 */
export function readPunchLocation(): Promise<PunchLocation> {
  if (!window.isSecureContext) return Promise.reject(new Error("Location needs the secure (HTTPS) portal address."));
  if (!navigator.geolocation) return Promise.reject(new Error("This browser cannot share your location. Use Chrome or Edge, or choose Work From Home."));
  return new Promise((resolve, reject) => {
    let best: GeolocationPosition | undefined;
    let watchId: number | undefined;
    let done = false;
    const finish = (position?: GeolocationPosition, error?: Error) => {
      if (done) return;
      done = true;
      if (watchId !== undefined) navigator.geolocation.clearWatch(watchId);
      window.clearTimeout(timer);
      if (position) resolve({ latitude: position.coords.latitude, longitude: position.coords.longitude, accuracy: position.coords.accuracy });
      else reject(error ?? new Error("Your location could not be found. Turn on location services and try again."));
    };
    const timer = window.setTimeout(() => best ? finish(best) : finish(undefined, new Error("Finding your location took too long. Allow location for this site and try again.")), 20000);
    watchId = navigator.geolocation.watchPosition(
      position => {
        if (![position.coords.latitude, position.coords.longitude, position.coords.accuracy].every(Number.isFinite)) return;
        if (!best || position.coords.accuracy < best.coords.accuracy) best = position;
        if (position.coords.accuracy <= 100) finish(position);
      },
      error => {
        if (error.code === 1) finish(undefined, new Error("Location permission is off. Allow location for this site to punch in from the office, or choose Work From Home."));
        else if (!best && error.code === 2) finish(undefined, new Error("Your device could not find a location. Turn on Windows location services and Wi-Fi, then try again."));
      },
      { enableHighAccuracy: true, timeout: 20000, maximumAge: 0 },
    );
  });
}
