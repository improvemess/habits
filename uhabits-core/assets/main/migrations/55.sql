insert or replace into ShareOutbox(share, kind, timestamp, updated_at) select id, 'META', 0, 0 from Shares where ended = 0;
