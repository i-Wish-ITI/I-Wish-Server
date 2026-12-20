INSERT INTO users (full_name, email, password_hash, birthday, avatar) VALUES
  ('Zeinab Hamdy', 'zeinab@mail.com', '65536:ikjrTpSLj36mlekdVXrMIQ==:hqvdp3InvgwPxxZUyF6GiYtkENy/X7pQMDGDezxioGQ=', DATE('2004-09-22'), '1'),
  ('Sara Ali',     'sara@mail.com',   '65536:e2eA3kkw7PfeW4UknDULEw==:O21CI3YNJnr9Nf5AcBqGqC+0Lr8mEZ5C61QPwl3iD8Y=', DATE('2003-12-19'), '2'),
  ('Omar Khaled',  'omar@mail.com',   '65536:grof/zFe07VMvY0HFL267g==:uU2UoPUORKfkxk59BjydjPsGDcw0PWYg6GJUqVppdIY=', DATE('2004-03-02'), '3'),
  ('Mona Samy',    'mona@mail.com',   '65536:zdUSl6J8c7Oi8flVwO6agw==:RdUowOMr+8tQlWfIRP4//iPmCKFxAmxQVDf/TO/TP1M=', DATE('2004-06-11'), '4'),
  ('Hady Wael',    'hady@mail.com',   '65536:ZphhhwjvMpNgmZ590Iw5Ww==:EGtZH3OGazbgk+3sLxLzGJQ5dM9Ubgx0mRm9BQaap/s=', NULL,               '5'),
  ('Nour Hany',    'nour@mail.com',   '65536:B74Esrj2UGNvK34ObpkRRg==:XqIWPAM3wShx+rN9jcvKQYIcJDrlzhukbf9GBhvVBMQ=', DATE('2004-01-30'), '1');

INSERT INTO friendships (user_a_id, user_b_id) VALUES
  (1, 2), (1, 3), (1, 4), (1, 6), (2, 3), (2, 4), (3, 4);

INSERT INTO friend_requests (sender_id, receiver_id, status) VALUES
  (1, 2, 'ACCEPTED'),
  (5, 1, 'PENDING'),
  (6, 2, 'PENDING');

INSERT INTO catalog_items (name, description, category, price, image_path) VALUES
  ('Wireless headphones',      'Over-ear, noise cancelling',          'TECH',    1200.00, '/com/iwish/server/images/p_wireless_headphones.png'),
  ('Smart watch',              'Fitness tracking and notifications',  'TECH',    2400.00, '/com/iwish/server/images/p_smart_watch.png'),
  ('Bluetooth speaker',        'Portable, waterproof',                'TECH',     850.00, '/com/iwish/server/images/p_bluetooth_speaker.png'),
  ('Power bank 20000 mAh',     'Fast charging, two ports',            'TECH',     650.00, '/com/iwish/server/images/p_power_bank.png'),
  ('Mechanical keyboard',      'Arabic and English keycaps',          'TECH',    1500.00, '/com/iwish/server/images/p_mechanical_keyboard.png'),
  ('Wireless mouse',           'Silent clicks',                       'TECH',     450.00, '/com/iwish/server/images/p_wireless_mouse.png'),
  ('Desk lamp',                'LED, three light colours',            'HOME',     300.00, '/com/iwish/server/images/p_desk_lamp.png'),
  ('Scented candle set',       'Three candles',                       'HOME',     250.00, '/com/iwish/server/images/p_scented_candle_set.png'),
  ('Coffee mug set',           'Four ceramic mugs',                   'HOME',     280.00, '/com/iwish/server/images/p_coffee_mug_set.png'),
  ('Indoor plant with pot',    'Easy to care for',                    'HOME',     350.00, '/com/iwish/server/images/p_indoor_plant_with_pot.png'),
  ('Throw blanket',            'Soft fleece',                         'HOME',     520.00, '/com/iwish/server/images/p_throw_blanket.png'),
  ('Novel set',                'Three bestselling novels',            'BOOKS',    450.00, '/com/iwish/server/images/p_novel_set.png'),
  ('Cookbook',                 'Easy home recipes',                   'BOOKS',    380.00, '/com/iwish/server/images/p_cookbook.png'),
  ('Journal and pen set',      'Dotted pages',                        'BOOKS',    220.00, '/com/iwish/server/images/p_journal_and_pen_set.png'),
  ('Poetry collection',        'Classic Arabic poetry',               'BOOKS',    300.00, '/com/iwish/server/images/p_poetry_collection.png'),
  ('Backpack',                 'Laptop pocket, water resistant',      'FASHION',  650.00, '/com/iwish/server/images/p_backpack.png'),
  ('Sunglasses',               'UV protection',                       'FASHION',  700.00, '/com/iwish/server/images/p_sunglasses.png'),
  ('Leather wallet',           'Slim, card slots',                    'FASHION',  480.00, '/com/iwish/server/images/p_leather_wallet.png'),
  ('Scarf',                    'Wool blend',                          'FASHION',  320.00, '/com/iwish/server/images/p_scarf.png'),
  ('Sneakers',                 'Everyday running shoes',              'FASHION', 1800.00, '/com/iwish/server/images/p_sneakers.png'),
  ('Perfume',                  '100 ml',                              'OTHER',   1100.00, '/com/iwish/server/images/p_perfume.png'),
  ('Board game',               'For 2 to 6 players',                  'OTHER',    600.00, '/com/iwish/server/images/p_board_game.png'),
  ('Gym membership (1 month)', 'Any branch',                          'OTHER',    900.00, '/com/iwish/server/images/p_gym_membership.png'),
  ('Photo frame',              'Fits a 20 x 25 cm photo',             'OTHER',    200.00, '/com/iwish/server/images/p_photo_frame.png'),
  ('Puzzle 1000 pieces',       'Landscape picture',                   'OTHER',    260.00, '/com/iwish/server/images/p_puzzle_1000_pieces.png');

INSERT INTO wish_items (owner_id, catalog_item_id, price, note, collected_amount, status, completed_at) VALUES
  (2,  1, 1200.00, 'Black or white please',  720.00, 'COLLECTING', NULL),
  (3, 16,  650.00, 'Any dark colour',        520.00, 'COLLECTING', NULL),
  (1,  7,  300.00, NULL,                     300.00, 'FUNDED',     TIMESTAMP('2026-12-07 20:15:00')),
  (1, 12,  450.00, 'Mystery or adventure',     0.00, 'OPEN',       NULL),
  (1,  1, 1200.00, NULL,                     300.00, 'COLLECTING', NULL),
  (1, 16,  650.00, NULL,                     100.00, 'COLLECTING', NULL),
  (4, 21, 1100.00, NULL,                       0.00, 'OPEN',       NULL);

INSERT INTO contributions (wish_item_id, contributor_id, amount) VALUES
  (1, 1, 300.00), (1, 3, 220.00), (1, 4, 200.00),
  (2, 2, 150.00), (2, 1, 250.00), (2, 4, 120.00),
  (3, 2, 100.00), (3, 3, 120.00), (3, 4,  80.00),
  (5, 2, 200.00), (5, 6, 100.00),
  (6, 3, 100.00);

INSERT INTO gift_chat_members (wish_item_id, user_id) VALUES
  (1, 1), (1, 3), (1, 4),
  (2, 1), (2, 2), (2, 4),
  (3, 2), (3, 3), (3, 4),
  (5, 2), (5, 6),
  (6, 3);

INSERT INTO notifications (user_id, type, wish_item_id, from_user_id, message, amount, percent, video_key, is_read) VALUES
  (1, 'REQUEST_ACCEPTED', NULL, 2, 'Sara Ali accepted your friend request', NULL, NULL, NULL, 1),
  (1, 'FRIEND_REQUEST',   NULL, 5, 'Hady Wael sent you a friend request',   NULL, NULL, NULL, 0),
  (1, 'PROGRESS',         1,    4, 'Mona chipped in EGP 200 for Sara''s headphones: 60%, EGP 480 left', 200.00, 60, NULL, 0),
  (3, 'PROGRESS',         1,    4, 'Mona chipped in EGP 200 for Sara''s headphones: 60%, EGP 480 left', 200.00, 60, NULL, 0),
  (2, 'GIFT_COMPLETE',    3,    NULL, 'The desk lamp for Zeinab is complete. Thank you!', NULL, 100, NULL, 0),
  (3, 'GIFT_COMPLETE',    3,    NULL, 'The desk lamp for Zeinab is complete. Thank you!', NULL, 100, NULL, 1),
  (4, 'GIFT_COMPLETE',    3,    NULL, 'The desk lamp for Zeinab is complete. Thank you!', NULL, 100, NULL, 0),
  (1, 'GIFT_READY',       3,    NULL, 'Your wish came true! The desk lamp was gifted by Sara, Omar and Mona', NULL, 100, NULL, 0);
