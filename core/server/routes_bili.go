package server

import (
	"encoding/base64"
	"errors"
	"net/http"
	"strconv"
	"strings"
	"time"

	qrcode "github.com/skip2/go-qrcode"

	"douyin/internal/bili"
	"douyin/internal/media"
)

type biliVideoDTO struct {
	AID        int64  `json:"aid"`
	BVID       string `json:"bvid"`
	CID        int64  `json:"cid"`
	Title      string `json:"title"`
	Cover      string `json:"cover"`
	DurationMs int64  `json:"durationMs"`
	PubDate    int64  `json:"pubDate"`
	PubText    string `json:"pubText"`
	Author     string `json:"author"`
	AuthorMID  int64  `json:"authorMid"`
	Avatar     string `json:"avatar"`
	View       int64  `json:"view"`
	Danmaku    int64  `json:"danmaku"`
	Reply      int64  `json:"reply"`
	Like       int64  `json:"like"`
	Coin       int64  `json:"coin"`
	Favorite   int64  `json:"favorite"`
	Share      int64  `json:"share"`
	Desc       string `json:"desc"`
	TName      string `json:"tname"`
	RcmdReason string `json:"rcmdReason"`
}

func mapBiliVideos(list []bili.Video) []biliVideoDTO {
	out := make([]biliVideoDTO, 0, len(list))
	for _, v := range list {
		out = append(out, biliVideoDTO{
			AID:        v.AID,
			BVID:       v.BVID,
			CID:        v.CID,
			Title:      v.Title,
			Cover:      v.Cover,
			DurationMs: v.Duration.Milliseconds(),
			PubDate:    v.PubDate.UnixMilli(),
			PubText:    v.PubText,
			Author:     v.Owner.Name,
			AuthorMID:  v.Owner.MID,
			Avatar:     v.Owner.Avatar,
			View:       v.Stat.View,
			Danmaku:    v.Stat.Danmaku,
			Reply:      v.Stat.Reply,
			Like:       v.Stat.Like,
			Coin:       v.Stat.Coin,
			Favorite:   v.Stat.Favorite,
			Share:      v.Stat.Share,
			Desc:       v.Desc,
			TName:      v.TName,
			RcmdReason: v.RcmdReason,
		})
	}
	return out
}

func mapBiliComments(list []bili.Comment) []map[string]any {
	out := make([]map[string]any, 0, len(list))
	for _, c := range list {
		pics := make([]string, 0, len(c.Pictures))
		for _, p := range c.Pictures {
			pics = append(pics, p.URL)
		}
		out = append(out, map[string]any{
			"id":         strconv.FormatInt(c.RPID, 10),
			"rpid":       c.RPID,
			"mid":        c.MID,
			"author":     c.Author,
			"avatar":     c.Avatar,
			"level":      c.Level,
			"vip":        c.VIP,
			"pinned":     c.Pinned,
			"replyTo":    c.ReplyTo,
			"text":       c.Content,
			"place":      c.Location,
			"likes":      c.Likes,
			"liked":      c.Liked,
			"replies":    c.ReplyCount,
			"createdAt":  c.Created.UnixMilli(),
			"pics":       pics,
		})
	}
	return out
}

func (s *Server) handleBiliPartitions(w http.ResponseWriter, r *http.Request) {
	parts := make([]map[string]any, 0, len(bili.HomePartitions))
	for _, p := range bili.HomePartitions {
		parts = append(parts, map[string]any{"id": p.ID, "name": p.Name})
	}
	ranks := make([]map[string]any, 0, len(bili.RankCategories))
	for _, p := range bili.RankCategories {
		ranks = append(ranks, map[string]any{"id": p.ID, "name": p.Name})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"home": parts,
		"rank": ranks,
	})
}

func (s *Server) handleBiliRecommend(w http.ResponseWriter, r *http.Request) {
	idx, _ := strconv.Atoi(r.URL.Query().Get("idx"))
	if idx <= 0 {
		idx = 1
	}
	items, err := s.getBili().Recommend(r.Context(), idx)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items": mapBiliVideos(items),
	})
}

func (s *Server) handleBiliRegion(w http.ResponseWriter, r *http.Request) {
	tid, _ := strconv.Atoi(r.URL.Query().Get("tid"))
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page <= 0 {
		page = 1
	}
	items, hasMore, err := s.getBili().RegionFeed(r.Context(), tid, page)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapBiliVideos(items),
		"hasMore": hasMore,
	})
}

func (s *Server) handleBiliPopular(w http.ResponseWriter, r *http.Request) {
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page <= 0 {
		page = 1
	}
	items, hasMore, err := s.getBili().Popular(r.Context(), page)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapBiliVideos(items),
		"hasMore": hasMore,
	})
}

func (s *Server) handleBiliRanking(w http.ResponseWriter, r *http.Request) {
	rid, _ := strconv.Atoi(r.URL.Query().Get("rid"))
	items, err := s.getBili().Ranking(r.Context(), rid)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items": mapBiliVideos(items),
	})
}

func (s *Server) handleBiliSearch(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing q"))
		return
	}
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page <= 0 {
		page = 1
	}
	items, hasMore, err := s.getBili().Search(r.Context(), q, page)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapBiliVideos(items),
		"hasMore": hasMore,
	})
}

func (s *Server) handleBiliHot(w http.ResponseWriter, r *http.Request) {
	words, err := s.getBili().HotSearch(r.Context())
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	items := make([]map[string]any, 0, len(words))
	for _, wItem := range words {
		items = append(items, map[string]any{
			"keyword":  wItem.Keyword,
			"showName": wItem.ShowName,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleBiliDetail(w http.ResponseWriter, r *http.Request) {
	bvid := strings.TrimSpace(r.URL.Query().Get("bvid"))
	if bvid == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing bvid"))
		return
	}
	cli := s.getBili()
	detail, err := cli.VideoDetail(r.Context(), bvid)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	related, _ := cli.Related(r.Context(), bvid)
	var rel bili.VideoRelation
	if cli.LoggedIn() {
		rel, _ = cli.VideoRelation(r.Context(), bvid)
	}

	pages := make([]map[string]any, 0, len(detail.Pages))
	for _, p := range detail.Pages {
		pages = append(pages, map[string]any{
			"cid":        p.CID,
			"index":      p.Index,
			"part":       p.Part,
			"durationMs": p.Duration.Milliseconds(),
		})
	}
	var season any
	if detail.Season != nil {
		eps := make([]map[string]any, 0, len(detail.Season.Episodes))
		for _, ep := range detail.Season.Episodes {
			eps = append(eps, map[string]any{
				"aid":        ep.AID,
				"bvid":       ep.BVID,
				"cid":        ep.CID,
				"title":      ep.Title,
				"cover":      ep.Cover,
				"durationMs": ep.Duration.Milliseconds(),
			})
		}
		season = map[string]any{
			"id":       detail.Season.ID,
			"title":    detail.Season.Title,
			"episodes": eps,
		}
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"video":   mapBiliVideos([]bili.Video{detail.Video})[0],
		"pages":   pages,
		"season":  season,
		"related": mapBiliVideos(related),
		"relation": map[string]any{
			"liked":     rel.Liked,
			"coins":     rel.Coins,
			"favorited": rel.Favorited,
		},
	})
}

func toMediaDASH(cand *bili.DASHStream, duration time.Duration) *media.DASHSource {
	if cand == nil {
		return nil
	}
	src := &media.DASHSource{
		Video: media.DASHTrack{
			URLs:       cand.Video.URLs,
			InitRange:  cand.Video.InitRange,
			IndexRange: cand.Video.IndexRange,
			Bandwidth:  cand.Video.Bandwidth,
			Codecs:     cand.Video.Codecs,
			Width:      cand.Video.Width,
			Height:     cand.Video.Height,
			FrameRate:  cand.Video.FrameRate,
		},
		Duration:       duration,
		ForceMuxedFMP4: cand.Video.CodecID != 13,
	}
	if cand.Audio != nil {
		src.Audio = &media.DASHTrack{
			URLs:       cand.Audio.URLs,
			InitRange:  cand.Audio.InitRange,
			IndexRange: cand.Audio.IndexRange,
			Bandwidth:  cand.Audio.Bandwidth,
			Codecs:     cand.Audio.Codecs,
		}
	}
	return src
}

func biliQualityLabel(pb bili.Playback, qn int) string {
	for _, q := range pb.AcceptQualities {
		if q.QN == qn && q.Label != "" {
			return q.Label
		}
	}
	if pb.QualityLabel != "" {
		return pb.QualityLabel
	}
	switch qn {
	case 120:
		return "4K"
	case 116:
		return "1080P60"
	case 112:
		return "1080P+"
	case 80:
		return "1080P"
	case 64:
		return "720P"
	case 32:
		return "480P"
	case 16:
		return "360P"
	default:
		return "自动"
	}
}

func (s *Server) handleBiliPlay(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	var req struct {
		BVID string `json:"bvid"`
		CID  int64  `json:"cid"`
		QN   int    `json:"qn"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	req.BVID = strings.TrimSpace(req.BVID)
	if req.BVID == "" || req.CID <= 0 {
		writeError(w, http.StatusBadRequest, errors.New("missing bvid or cid"))
		return
	}
	if req.QN <= 0 {
		req.QN = 80
	}
	cli := s.getBili()
	pb, err := cli.PlayURL(r.Context(), req.BVID, req.CID, req.QN)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}

	var (
		routeID  string
		proxyURL string
		chosenQN = pb.Quality
		chosenLB = pb.QualityLabel
		lastErr  error
	)

	var dashCandidates []*bili.DASHStream
	if pb.DASH != nil {
		dashCandidates = append(dashCandidates, pb.DASH)
	}
	dashCandidates = append(dashCandidates, pb.FallbackDASH...)

	for _, cand := range dashCandidates {
		if cand == nil || len(cand.Video.URLs) == 0 {
			continue
		}
		dashSrc := toMediaDASH(cand, pb.Duration)
		opts := media.StreamOptions{
			Headers:  pb.MediaHeaders,
			Client:   cli.MediaClient(),
			DASH:     dashSrc,
			Loudness: pb.Loudness,
		}
		rid, pu, rerr := s.streams.register(r.Context(), cand.Video.URLs[0], opts, true)
		if rerr == nil {
			routeID, proxyURL = rid, pu
			chosenQN = cand.Video.ID
			chosenLB = biliQualityLabel(pb, chosenQN)
			break
		}
		lastErr = rerr
	}

	if proxyURL == "" {
		fallbackURLs := bili.OrderMediaURLs(pb.DurlURL, pb.DurlBackupURLs)
		if len(fallbackURLs) == 0 {
			fallbackURLs = bili.OrderMediaURLs(pb.URL, pb.BackupURLs)
		}
		opts := media.StreamOptions{
			Headers:  pb.MediaHeaders,
			Client:   cli.MediaClient(),
			Loudness: pb.Loudness,
		}
		for _, u := range fallbackURLs {
			rid, pu, rerr := s.streams.register(r.Context(), u, opts, true)
			if rerr == nil {
				routeID, proxyURL = rid, pu
				break
			}
			lastErr = rerr
		}
	}

	if proxyURL == "" {
		if lastErr == nil {
			lastErr = errors.New("no playable bilibili stream")
		}
		writeError(w, http.StatusBadGateway, lastErr)
		return
	}

	qualities := make([]map[string]any, 0, len(pb.AcceptQualities))
	for _, q := range pb.AcceptQualities {
		qualities = append(qualities, map[string]any{
			"qn":        q.QN,
			"label":     q.Label,
			"needLogin": q.NeedLogin,
			"needVip":   q.NeedVIP,
		})
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"routeId":         routeID,
		"proxyUrl":        proxyURL,
		"quality":         chosenQN,
		"qualityLabel":    chosenLB,
		"acceptQualities": qualities,
		"durationMs":      pb.Duration.Milliseconds(),
	})
}

func (s *Server) handleBiliDanmaku(w http.ResponseWriter, r *http.Request) {
	cid, _ := strconv.ParseInt(r.URL.Query().Get("cid"), 10, 64)
	if cid <= 0 {
		writeError(w, http.StatusBadRequest, errors.New("missing cid"))
		return
	}
	durMs, _ := strconv.ParseInt(r.URL.Query().Get("durationMs"), 10, 64)
	if durMs <= 0 {
		durMs = 10 * 60 * 1000
	}
	items, err := s.getBili().Danmaku(r.Context(), cid, time.Duration(durMs)*time.Millisecond)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	out := make([]map[string]any, 0, len(items))
	for _, d := range items {
		out = append(out, map[string]any{
			"id":    strconv.FormatInt(d.ID, 10),
			"atMs":  d.At.Milliseconds(),
			"mode":  d.Mode,
			"color": d.Color,
			"text":  d.Text,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": out})
}

func (s *Server) handleBiliComments(w http.ResponseWriter, r *http.Request) {
	aid, _ := strconv.ParseInt(r.URL.Query().Get("aid"), 10, 64)
	if aid <= 0 {
		writeError(w, http.StatusBadRequest, errors.New("missing aid"))
		return
	}
	offset := r.URL.Query().Get("offset")
	sortMode, _ := strconv.Atoi(r.URL.Query().Get("sort"))
	page, err := s.getBili().Comments(r.Context(), aid, offset, sortMode)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":        mapBiliComments(page.Items),
		"nextOffset":   page.NextOffset,
		"hasMore":      page.HasMore,
		"total":        page.Total,
		"guestLimited": page.GuestLimited,
	})
}

func (s *Server) handleBiliReplies(w http.ResponseWriter, r *http.Request) {
	aid, _ := strconv.ParseInt(r.URL.Query().Get("aid"), 10, 64)
	rpid, _ := strconv.ParseInt(r.URL.Query().Get("rpid"), 10, 64)
	pageNum, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if aid <= 0 || rpid <= 0 {
		writeError(w, http.StatusBadRequest, errors.New("missing aid or rpid"))
		return
	}
	if pageNum <= 0 {
		pageNum = 1
	}
	page, err := s.getBili().Replies(r.Context(), aid, rpid, pageNum)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapBiliComments(page.Items),
		"hasMore": page.HasMore,
		"total":   page.Total,
	})
}

func (s *Server) handleBiliAuthStatus(w http.ResponseWriter, r *http.Request) {
	cli := s.getBili()
	acc := cli.CurrentAccount()
	writeJSON(w, http.StatusOK, map[string]any{
		"loggedIn": cli.LoggedIn(),
		"account": map[string]any{
			"mid":      acc.MID,
			"name":     acc.Name,
			"avatar":   acc.Avatar,
			"level":    acc.Level,
			"vipType":  acc.VIPType,
			"vipLabel": acc.VIPLabel,
			"coins":    acc.Coins,
		},
	})
}

func (s *Server) handleBiliAuthQR(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	qr, err := s.getBili().QRGenerate(r.Context())
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	pngBytes, err := qrcode.Encode(qr.URL, qrcode.Medium, 280)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"url":         qr.URL,
		"key":         qr.Key,
		"qrPngBase64": base64.StdEncoding.EncodeToString(pngBytes),
	})
}

func (s *Server) handleBiliAuthPoll(w http.ResponseWriter, r *http.Request) {
	key := strings.TrimSpace(r.URL.Query().Get("key"))
	if key == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing key"))
		return
	}
	res, err := s.getBili().QRPoll(r.Context(), key)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	statusStr := "waiting"
	switch res.Status {
	case bili.QRScanned:
		statusStr = "scanned"
	case bili.QRExpired:
		statusStr = "expired"
	case bili.QRSuccess:
		statusStr = "success"
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"status":  statusStr,
		"message": res.Message,
		"account": map[string]any{
			"mid":      res.Account.MID,
			"name":     res.Account.Name,
			"avatar":   res.Account.Avatar,
			"level":    res.Account.Level,
			"vipType":  res.Account.VIPType,
			"vipLabel": res.Account.VIPLabel,
			"coins":    res.Account.Coins,
		},
	})
}

func (s *Server) handleBiliAuthLogout(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	if err := s.getBili().Logout(r.Context()); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *Server) handleBiliInteract(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	var req struct {
		Action string `json:"action"`
		BVID   string `json:"bvid"`
		Like   bool   `json:"like"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	cli := s.getBili()
	var err error
	switch req.Action {
	case "like":
		err = cli.LikeVideo(r.Context(), req.BVID, req.Like)
	case "coin":
		err = cli.CoinVideo(r.Context(), req.BVID, 1, true)
	case "triple":
		_, err = cli.TripleVideo(r.Context(), req.BVID)
	default:
		err = errors.New("unsupported action")
	}
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	rel, _ := cli.VideoRelation(r.Context(), req.BVID)
	writeJSON(w, http.StatusOK, map[string]any{
		"ok": true,
		"relation": map[string]any{
			"liked":     rel.Liked,
			"coins":     rel.Coins,
			"favorited": rel.Favorited,
		},
	})
}

func (s *Server) handleBiliLiveRecommend(w http.ResponseWriter, r *http.Request) {
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page <= 0 {
		page = 1
	}
	rooms, hasMore, err := s.getBili().LiveRecommend(r.Context(), page)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	items := make([]map[string]any, 0, len(rooms))
	for _, rm := range rooms {
		items = append(items, map[string]any{
			"roomId":   rm.RoomID,
			"uid":      rm.UID,
			"title":    rm.Title,
			"uname":    rm.UName,
			"face":     rm.Face,
			"cover":    rm.Cover,
			"areaName": rm.AreaName,
			"online":   rm.Online,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   items,
		"hasMore": hasMore,
	})
}

func (s *Server) handleBiliLivePlay(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	var req struct {
		RoomID int64 `json:"roomId"`
		QN     int   `json:"qn"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if req.RoomID <= 0 {
		writeError(w, http.StatusBadRequest, errors.New("missing roomId"))
		return
	}
	cli := s.getBili()
	pb, err := cli.LivePlayURL(r.Context(), req.RoomID, req.QN)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	opts := media.StreamOptions{
		Headers: pb.MediaHeaders,
		Client:  cli.MediaClient(),
	}
	var (
		routeID  string
		proxyURL string
		lastErr  error
	)
	for _, u := range pb.URLs {
		rid, pu, rerr := s.streams.register(r.Context(), u, opts, false)
		if rerr == nil {
			routeID, proxyURL = rid, pu
			break
		}
		lastErr = rerr
	}
	if proxyURL == "" {
		if lastErr == nil {
			lastErr = errors.New("no playable live stream")
		}
		writeError(w, http.StatusBadGateway, lastErr)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"routeId":      routeID,
		"proxyUrl":     proxyURL,
		"roomId":       pb.RoomID,
		"title":        pb.Title,
		"uname":        pb.UName,
		"face":         pb.Face,
		"online":       pb.Online,
		"quality":      pb.Quality,
		"qualityLabel": pb.QualityLabel,
	})
}
