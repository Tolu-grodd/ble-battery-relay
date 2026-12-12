CREATE TABLE IF NOT EXISTS reading (
  t    INTEGER NOT NULL,   -- unix seconds
  soc  INTEGER NOT NULL,   -- battery percent, 0-100
  volts REAL               -- optional
);
CREATE INDEX IF NOT EXISTS idx_reading_t ON reading (t);

-- Small key/value store: cached Tuya token, call counter, quota block, status cache.
CREATE TABLE IF NOT EXISTS kv (
  k TEXT PRIMARY KEY,
  v TEXT NOT NULL
);
