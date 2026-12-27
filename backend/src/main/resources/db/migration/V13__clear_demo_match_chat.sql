-- Clear the demo match again on deployment, even if V12 has already run.
DELETE FROM chat_messages WHERE match_id = 'demo';
