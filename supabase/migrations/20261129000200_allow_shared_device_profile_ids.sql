-- A device-local profile UUID can be shared by multiple account profiles on one device.
-- The account primary key (profiles.id) remains the upsert conflict target.
DROP INDEX IF EXISTS public.profiles_local_profile_id_unique;
