-- Add optional default weather location to assistant_settings
ALTER TABLE assistant_settings
    ADD COLUMN default_location VARCHAR(100) NULL;
