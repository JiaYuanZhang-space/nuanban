export interface Config {
  port: number;
  dbPath: string;
}

export function loadConfig(): Config {
  return {
    port: Number(process.env.PORT ?? 8080),
    dbPath: process.env.DB_PATH ?? 'nuanban.db',
  };
}
