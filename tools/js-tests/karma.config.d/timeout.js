// Mocha stops a test after 2 s by default. The digit search tests take longer on JS.
config.set({ client: { mocha: { timeout: 60000 } }, browserNoActivityTimeout: 120000 });
