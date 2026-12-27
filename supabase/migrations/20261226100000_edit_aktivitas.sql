create function public.update_activity(activity uuid, new_title text, new_description text) returns void
language sql security invoker set search_path = '' as $$
  update public.activities set title = new_title, description = new_description
  where id = activity and user_id = auth.uid()
$$;
revoke execute on function public.update_activity(uuid, text, text) from public, anon;
grant execute on function public.update_activity(uuid, text, text) to authenticated;
