-- Add the requested catalog entry without changing any classroom's equipment.
INSERT INTO equipment (equipment_id, name) VALUES
    ('00000000-0000-0000-0000-000000000003', 'BLACKBOARD')
ON CONFLICT (name) DO NOTHING;
