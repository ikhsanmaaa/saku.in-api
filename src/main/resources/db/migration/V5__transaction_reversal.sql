ALTER TABLE transaction
    ADD COLUMN reversal_of UUID UNIQUE REFERENCES transaction(id);
