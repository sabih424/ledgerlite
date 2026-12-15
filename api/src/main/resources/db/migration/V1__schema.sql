CREATE TABLE category (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(60) NOT NULL UNIQUE
);

CREATE TABLE merchant_rule (
    id          BIGSERIAL PRIMARY KEY,
    pattern     VARCHAR(120) NOT NULL,
    category_id BIGINT NOT NULL REFERENCES category(id) ON DELETE CASCADE,
    priority    INT NOT NULL DEFAULT 0,
    UNIQUE (pattern)
);

CREATE TABLE import_batch (
    id              BIGSERIAL PRIMARY KEY,
    filename        VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    rows_total      INT NOT NULL,
    rows_inserted   INT NOT NULL,
    rows_duplicate  INT NOT NULL,
    rows_rejected   INT NOT NULL
);

-- amount_cents: negative = money out, positive = money in. Money is never stored as floating point.
CREATE TABLE txn (
    id              BIGSERIAL PRIMARY KEY,
    posted_on       DATE NOT NULL,
    description     VARCHAR(255) NOT NULL,
    amount_cents    BIGINT NOT NULL,
    category_id     BIGINT REFERENCES category(id) ON DELETE SET NULL,
    import_hash     CHAR(64) NOT NULL UNIQUE,
    import_batch_id BIGINT REFERENCES import_batch(id) ON DELETE SET NULL
);
CREATE INDEX txn_posted_on_idx ON txn (posted_on);
CREATE INDEX txn_category_month_idx ON txn (category_id, posted_on);

CREATE TABLE budget (
    id          BIGSERIAL PRIMARY KEY,
    category_id BIGINT NOT NULL REFERENCES category(id) ON DELETE CASCADE,
    month       DATE NOT NULL CHECK (EXTRACT(DAY FROM month) = 1),
    limit_cents BIGINT NOT NULL CHECK (limit_cents >= 0),
    UNIQUE (category_id, month)
);

INSERT INTO category (name) VALUES
    ('Groceries'), ('Dining'), ('Transit'), ('Rent'), ('Utilities'),
    ('Entertainment'), ('Shopping'), ('Income');

INSERT INTO merchant_rule (pattern, category_id, priority)
SELECT p, c.id, pr FROM (VALUES
    ('no frills', 'Groceries', 10), ('loblaws', 'Groceries', 10), ('metro', 'Groceries', 5),
    ('tim hortons', 'Dining', 10), ('starbucks', 'Dining', 10), ('uber eats', 'Dining', 20),
    ('presto', 'Transit', 10), ('go transit', 'Transit', 10), ('uber', 'Transit', 5),
    ('rent', 'Rent', 10), ('hydro', 'Utilities', 10), ('rogers', 'Utilities', 10),
    ('netflix', 'Entertainment', 10), ('cineplex', 'Entertainment', 10),
    ('amazon', 'Shopping', 10), ('payroll', 'Income', 10)
) AS v(p, cname, pr) JOIN category c ON c.name = v.cname;
