-- Give existing customers permanent numbers once, without changing their UUIDs or details.
ALTER TABLE customers ADD COLUMN customer_number BIGINT;

WITH numbered AS (
    SELECT customer_id, row_number() OVER (ORDER BY display_name, customer_id) AS number
    FROM customers
)
UPDATE customers SET customer_number = numbered.number
FROM numbered WHERE customers.customer_id = numbered.customer_id;

CREATE SEQUENCE customer_number_seq OWNED BY customers.customer_number;
SELECT setval('customer_number_seq', GREATEST(COALESCE(MAX(customer_number), 0), 1), COUNT(*) > 0)
FROM customers;
ALTER TABLE customers ALTER COLUMN customer_number SET DEFAULT nextval('customer_number_seq');
ALTER TABLE customers ALTER COLUMN customer_number SET NOT NULL;
ALTER TABLE customers ADD CONSTRAINT customers_number_unique UNIQUE (customer_number);
ALTER TABLE customers ADD CONSTRAINT customers_number_positive CHECK (customer_number > 0);
