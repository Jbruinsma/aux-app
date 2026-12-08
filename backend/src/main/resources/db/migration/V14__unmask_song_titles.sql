-- Puts back the 22 public song titles that ProfanityFilter masked before titles stopped being masked: one letter of
-- the word starred, as agreed for the site. Matched by public_id, and only while the title still reads as the masked
-- one, so a title someone already fixed is left alone (and nothing matches on a fresh database). The real "Skit #1",
-- "#2" and "#4" titles have a '#' of their own and aren't touched.
UPDATE music_pieces SET name = 'F*K SUMN' WHERE public_id = 'm_hVflgU' AND name = '### SUMN';
UPDATE music_pieces SET name = 'F*K U X2' WHERE public_id = 'm_OHjs5C' AND name = '### U X2';
UPDATE music_pieces SET name = 'N*de' WHERE public_id = 'm_0vvNgJ' AND name = '####';
UPDATE music_pieces SET name = 'R*pe Me' WHERE public_id = 'm_mVz8IU' AND name = '#### Me';
UPDATE music_pieces SET name = 'P*ss On Your Grave (feat. Kanye West)' WHERE public_id = 'm_dz9yXy' AND name = '#### On Your Grave (feat. Kanye West)';
UPDATE music_pieces SET name = 'P*ssy & Millions' WHERE public_id = 'm_eNlv0I' AND name = '##### & Millions';
UPDATE music_pieces SET name = 'F*CKING YOUNG / PERFECT (feat. Charlie Wilson, Chaz Bundick, Sydney Bennett & Kali Uchis)' WHERE public_id = 'm_sr24pF' AND name = '####### YOUNG / PERFECT (feat. Charlie Wilson, Chaz Bundick, Sydney Bennett & Kali Uchis)';
UPDATE music_pieces SET name = 'B*tch, Don’t Kill My Vibe' WHERE public_id = 'm_NK4KB5' AND name = '#####, Don’t Kill My Vibe';
UPDATE music_pieces SET name = 'B*tch, Don’t Kill My Vibe (Remix)' WHERE public_id = 'm_bChg7D' AND name = '#####, Don’t Kill My Vibe (Remix)';
UPDATE music_pieces SET name = 'X*X.' WHERE public_id = 'm_tG62I2' AND name = '###.';
UPDATE music_pieces SET name = 'Dubai Sh*t' WHERE public_id = 'm_irxDw5' AND name = 'Dubai ####';
UPDATE music_pieces SET name = 'Forgiveless (feat. Ol'' Dirty B*stard)' WHERE public_id = 'm_6FOqE0' AND name = 'Forgiveless (feat. Ol'' Dirty #######)';
UPDATE music_pieces SET name = 'Forgiveless (feat. Ol'' Dirty B*stard)' WHERE public_id = 'm_rlnAYt' AND name = 'Forgiveless (feat. Ol'' Dirty #######)';
UPDATE music_pieces SET name = 'GOODBYE B*TCH!' WHERE public_id = 'm_EyJ0Nn' AND name = 'GOODBYE #####!';
UPDATE music_pieces SET name = 'HYFR (Hell Ya F*cking Right)' WHERE public_id = 'm_9SizP1' AND name = 'HYFR (Hell Ya ####### Right)';
UPDATE music_pieces SET name = 'I Guess It’s F*ck Me' WHERE public_id = 'm_TEV8X4' AND name = 'I Guess It’s #### Me';
UPDATE music_pieces SET name = 'Ignant Sh*t' WHERE public_id = 'm_7nC7Gq' AND name = 'Ignant ####';
UPDATE music_pieces SET name = 'Janice ST*U' WHERE public_id = 'm_wYGsid' AND name = 'Janice ####';
UPDATE music_pieces SET name = 'Jumbotron Sh*t Poppin' WHERE public_id = 'm_kOYkYA' AND name = 'Jumbotron #### Poppin';
UPDATE music_pieces SET name = 'PERRO N*GRO' WHERE public_id = 'm_2RRw1u' AND name = 'PERRO #####';
UPDATE music_pieces SET name = 'That''s My B*tch' WHERE public_id = 'm_D6b3gB' AND name = 'That''s My #####';
UPDATE music_pieces SET name = 'Vigilante Sh*t' WHERE public_id = 'm_doCn5Z' AND name = 'Vigilante ####';
