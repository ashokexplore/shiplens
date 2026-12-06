-- A repository can be registered by its link instead of a local folder. ShipLens then fetches
-- its history into a folder of its own (stored in local_path) before each scan.
ALTER TABLE repository ADD COLUMN remote boolean NOT NULL DEFAULT false;
