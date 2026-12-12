ALTER TABLE event_process
    ADD CONSTRAINT uk_event_process_event_id UNIQUE (event_id);
