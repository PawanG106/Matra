ALTER TABLE grocery_items
    ADD COLUMN stocked_batch_id UUID REFERENCES inventory_batches(id) ON DELETE SET NULL;
