export const failures = [];
export const runtimeExceptions = [];
export const consoleMessages = [];
export const networkFailures = [];
export const transfers = [];
export const requestedUrls = [];
// How long the waits for a settled reading took; a wait that ran out shows a layout that kept moving.
export const settledReadings = { count: 0, totalMillis: 0, longestMillis: 0, unsettled: 0 };
