import { Pool } from 'pg';
import { loadConfig } from './config.ts';
import { runMigrations } from './db/migrate.ts';
import { PostgresRepository } from './db/postgresRepository.ts';
import { createOpenHarnexServer } from './http/server.ts';

async function main(): Promise<void> {
  const config = loadConfig();
  if (!config.databaseUrl) {
    throw new Error('DATABASE_URL environment variable is required to start OpenHarnex backend.');
  }

  const pool = new Pool({ connectionString: config.databaseUrl });
  const newlyApplied = await runMigrations(pool);
  console.log(`Database migrations verified. Newly applied: ${newlyApplied.length}`);

  const repo = new PostgresRepository(pool);
  const server = createOpenHarnexServer(repo, config);

  server.listen(config.port, '0.0.0.0', () => {
    console.log(`OpenHarnex backend listening on http://0.0.0.0:${config.port} (${config.nodeEnv})`);
  });

  const shutdown = async () => {
    console.log('Shutting down OpenHarnex backend...');
    server.close();
    await pool.end();
    process.exit(0);
  };

  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

main().catch((err) => {
  console.error('Fatal startup error:', err);
  process.exit(1);
});
