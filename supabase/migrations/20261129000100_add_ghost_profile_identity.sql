-- Extend the existing account profile without removing legacy columns.
-- local_profile_id is a UUID generated and retained on the Android device.
ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS ghost_name TEXT,
    ADD COLUMN IF NOT EXISTS local_profile_id UUID,
    ADD COLUMN IF NOT EXISTS display_name TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS profiles_local_profile_id_unique
    ON public.profiles (local_profile_id)
    WHERE local_profile_id IS NOT NULL;
