-- Deleting a club with all its data (task 2.4, design decision 10): one DELETE on club, ON DELETE CASCADE does the
-- rest. Only this function may delete clubs; the platform role may call it but has no DELETE right itself.

-- The function runs as the owner, which is subject to the forced row-level security of club.
CREATE POLICY club_owner_delete ON club FOR DELETE TO clubnesh_owner USING (true);
CREATE POLICY club_owner_select ON club FOR SELECT TO clubnesh_owner USING (true);

CREATE FUNCTION delete_club(p_club_id uuid) RETURNS boolean
	LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
	AS $$
BEGIN
	DELETE FROM club WHERE id = p_club_id;
	RETURN FOUND;
END
$$;

REVOKE ALL ON FUNCTION delete_club(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION delete_club(uuid) TO clubnesh_platform;
