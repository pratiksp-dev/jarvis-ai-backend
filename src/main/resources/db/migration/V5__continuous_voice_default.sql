-- Set active hands-free continuous conversation as the default after wake-word activation.
UPDATE assistant_settings
SET voice_mode = 'CONTINUOUS',
    standby_timeout_sec = 25
WHERE id = 1
  AND voice_mode = 'CLICK_TO_TALK';
