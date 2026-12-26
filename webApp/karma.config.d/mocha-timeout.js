// Mocha's default of 2 s per test is shorter than the timeouts of the Kotlin tests themselves (runTest), and
// the real-time browser timing test of the launch-site name index can pass it on a loaded machine. A test that
// hangs still fails, only later.
config.set({
    client: Object.assign({}, config.client, {
        mocha: Object.assign({}, (config.client || {}).mocha, { timeout: 30000 }),
    }),
});
