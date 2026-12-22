CREATE TABLE users (
    id            INTEGER       NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    full_name     VARCHAR(40)   NOT NULL,
    email         VARCHAR(120)  NOT NULL,
    password_hash VARCHAR(255)  NOT NULL,
    birthday      DATE,
    avatar        VARCHAR(3)   NOT NULL DEFAULT '1',
    show_online   SMALLINT       NOT NULL DEFAULT 1,
    created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_users       PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email)
);

CREATE TABLE friend_requests (
    id           INTEGER      NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    sender_id    INTEGER      NOT NULL,
    receiver_id  INTEGER      NOT NULL,
    status       VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_friend_requests PRIMARY KEY (id),
    CONSTRAINT fk_fr_sender       FOREIGN KEY (sender_id)   REFERENCES users (id),
    CONSTRAINT fk_fr_receiver     FOREIGN KEY (receiver_id) REFERENCES users (id),
    CONSTRAINT ck_fr_status       CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    CONSTRAINT ck_fr_two_users    CHECK (sender_id <> receiver_id)
);

CREATE TABLE friendships (
    user_a_id  INTEGER    NOT NULL,
    user_b_id  INTEGER    NOT NULL,
    created_at TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_friendships PRIMARY KEY (user_a_id, user_b_id),
    CONSTRAINT fk_f_user_a    FOREIGN KEY (user_a_id) REFERENCES users (id),
    CONSTRAINT fk_f_user_b    FOREIGN KEY (user_b_id) REFERENCES users (id),
    CONSTRAINT ck_f_order     CHECK (user_a_id < user_b_id)
);

CREATE TABLE catalog_items (
    id          INTEGER        NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    name        VARCHAR(150)   NOT NULL,
    description VARCHAR(1000),
    category    VARCHAR(10)    NOT NULL,
    price       DECIMAL(10,2)  NOT NULL,
    image_path  VARCHAR(255),
    source      VARCHAR(10)    NOT NULL DEFAULT 'ADMIN',
    source_id   VARCHAR(40),
    created_at  TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_catalog_items PRIMARY KEY (id),
    CONSTRAINT ck_cat_category  CHECK (category IN ('TECH', 'HOME', 'BOOKS', 'FASHION', 'OTHER')),
    CONSTRAINT ck_cat_price     CHECK (price > 0)
);

CREATE TABLE wish_items (
    id               INTEGER        NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    owner_id         INTEGER        NOT NULL,
    catalog_item_id  INTEGER        NOT NULL,
    price            DECIMAL(10,2)  NOT NULL,
    note             VARCHAR(120),
    collected_amount DECIMAL(10,2)  NOT NULL DEFAULT 0,
    status           VARCHAR(10)    NOT NULL DEFAULT 'OPEN',
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at     TIMESTAMP,
    CONSTRAINT pk_wish_items      PRIMARY KEY (id),
    CONSTRAINT fk_wi_owner        FOREIGN KEY (owner_id)        REFERENCES users (id),
    CONSTRAINT fk_wi_catalog      FOREIGN KEY (catalog_item_id) REFERENCES catalog_items (id),
    CONSTRAINT uq_wi_owner_item   UNIQUE (owner_id, catalog_item_id),
    CONSTRAINT ck_wi_price        CHECK (price > 0),
    CONSTRAINT ck_wi_collected    CHECK (collected_amount >= 0 AND collected_amount <= price),
    CONSTRAINT ck_wi_status       CHECK (status IN ('OPEN', 'COLLECTING', 'FUNDED'))
);

CREATE TABLE contributions (
    id             INTEGER        NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    wish_item_id   INTEGER        NOT NULL,
    contributor_id INTEGER        NOT NULL,
    amount         DECIMAL(10,2)  NOT NULL,
    created_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_contributions  PRIMARY KEY (id),
    CONSTRAINT fk_c_wish         FOREIGN KEY (wish_item_id)   REFERENCES wish_items (id),
    CONSTRAINT fk_c_contributor  FOREIGN KEY (contributor_id) REFERENCES users (id),
    CONSTRAINT ck_c_amount       CHECK (amount > 0)
);

CREATE TABLE gift_chat_members (
    wish_item_id INTEGER    NOT NULL,
    user_id      INTEGER    NOT NULL,
    joined_at    TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_gift_chat_members PRIMARY KEY (wish_item_id, user_id),
    CONSTRAINT fk_gcm_wish          FOREIGN KEY (wish_item_id) REFERENCES wish_items (id) ON DELETE CASCADE,
    CONSTRAINT fk_gcm_user          FOREIGN KEY (user_id)      REFERENCES users (id)
);


CREATE TABLE notifications (
    id           INTEGER        NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1),
    user_id      INTEGER        NOT NULL,
    type         VARCHAR(20)    NOT NULL,
    wish_item_id INTEGER,
    from_user_id INTEGER,
    message      VARCHAR(500)   NOT NULL,
    amount       DECIMAL(10,2),
    percent      INTEGER,
    video_key    VARCHAR(255),
    is_read      SMALLINT        NOT NULL DEFAULT 0,
    created_at   TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT fk_n_user        FOREIGN KEY (user_id)      REFERENCES users (id),
    CONSTRAINT fk_n_wish        FOREIGN KEY (wish_item_id) REFERENCES wish_items (id) ON DELETE CASCADE,
    CONSTRAINT fk_n_from        FOREIGN KEY (from_user_id) REFERENCES users (id),
    CONSTRAINT ck_n_type        CHECK (type IN ('FRIEND_REQUEST', 'REQUEST_ACCEPTED', 'PROGRESS',
                                                'PRICE_CHANGED', 'GIFT_COMPLETE', 'GIFT_READY')),
    CONSTRAINT ck_n_percent     CHECK (percent IS NULL OR (percent >= 0 AND percent <= 100))
);
