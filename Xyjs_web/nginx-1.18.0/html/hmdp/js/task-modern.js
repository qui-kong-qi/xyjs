(() => {
  const API = "/api";
  const state = {
    token: sessionStorage.getItem("token") || "",
    user: null,
    loginMode: "code",
    view: "campus",
    mineRole: "PUBLISHER",
    page: 1,
    pageSize: 12,
    tasks: [],
    mineTasks: [],
    currentTask: null,
    campusCategory: 0,
    campusPage: 1,
    campusPosts: [],
    hotPosts: [],
    currentPost: null,
    postComments: [],
    followingUsers: [],
    followingPosts: [],
    followingTasks: [],
    currentUserProfile: null,
    shopTypes: [],
    shopTypeId: null,
    shops: [],
    currentShop: null,
    shopVouchers: [],
    shopNotes: [],
    reviewComments: {},
    pendingPostImages: [],
    pendingReviewImages: []
  };

  const $ = (selector) => document.querySelector(selector);
  const $$ = (selector) => [...document.querySelectorAll(selector)];
  // 64 位 ID 必须始终按字符串处理；转换成 Number 会丢失精度并导致详情查询失败
  const sameId = (left, right) => String(left) === String(right);
  const loginScreen = $("#loginScreen");
  const appShell = $("#appShell");
  const taskGrid = $("#taskGrid");
  const mineGrid = $("#mineGrid");
  const detailContent = $("#detailContent");
  const modalBackdrop = $("#modalBackdrop");
  const drawerBackdrop = $("#drawerBackdrop");
  const postModalBackdrop = $("#postModalBackdrop");
  const postDrawerBackdrop = $("#postDrawerBackdrop");
  const postDetailContent = $("#postDetailContent");
  const shopDrawerBackdrop = $("#shopDrawerBackdrop");
  const shopDetailContent = $("#shopDetailContent");
  const reviewModalBackdrop = $("#reviewModalBackdrop");
  const userProfileBackdrop = $("#userProfileBackdrop");
  const userProfileContent = $("#userProfileContent");

  const statusMap = {
    0: { label: "待领取", className: "waiting" },
    1: { label: "进行中", className: "progress" },
    2: { label: "已完成", className: "success" },
    3: { label: "已取消", className: "cancelled" },
    4: { label: "核验中", className: "progress" }
  };
  const typeMap = {
    EXPRESS: "代取快递",
    PRINT: "打印资料",
    ERRAND: "跑腿代办",
    STUDY: "学习互助",
    OTHER: "其他任务"
  };
  const actionMap = {
    CLAIM: { label: "领取任务", path: "claim" },
    COMPLETE: { label: "提交核验", path: "complete" },
    VERIFY: { label: "核验通过", path: "verify" },
    CANCEL: { label: "取消任务", path: "cancel" }
  };
  const campusCategoryMap = {
    1: "打听",
    2: "投稿",
    3: "校园新闻",
    4: "宣传",
    5: "失物招领",
    6: "话题",
    7: "二手闲置"
  };

  async function request(path, options = {}) {
    const headers = { "Content-Type": "application/json", ...(options.headers || {}) };
    if (state.token) headers.authorization = state.token;
    // 调用方可以传入固定的 Idempotency-Key；没有传时才自动生成。
    if (options.method && options.method !== "GET" && !headers["Idempotency-Key"]) {
      headers["Idempotency-Key"] = createIdempotencyKey();
    }
    const response = await fetch(`${API}${path}`, { ...options, headers });
    if (response.status === 401) {
      clearSession();
      showLogin();
      throw new Error("登录已过期，请重新登录");
    }
    const payload = await response.json();
    if (!payload.success) {
      throw new Error(payload.errorMsg || "请求失败");
    }
    return payload;
  }

  function createIdempotencyKey() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      return window.crypto.randomUUID();
    }
    return `${Date.now()}-${Math.random().toString(16).slice(2)}`;
  }

  async function boot() {
    bindEvents();
    if (!state.token) {
      showLogin();
      return;
    }
    try {
      const me = await request("/user/me");
      state.user = me.data;
      enterApp();
      await Promise.all([loadCampus(), loadTasks(), loadMine()]);
    } catch (error) {
      showToast(error.message || "登录已失效");
      showLogin();
    }
  }

  function showLogin() {
    loginScreen.classList.remove("hidden");
    appShell.classList.add("hidden");
  }

  function enterApp() {
    loginScreen.classList.add("hidden");
    appShell.classList.remove("hidden");
    const name = state.user?.nickName || "校园用户";
    $("#userName").textContent = name;
    $("#userAvatar").innerHTML = state.user?.icon
      ? `<img src="${escapeHtml(state.user.icon)}" alt="头像" style="width:100%;height:100%;object-fit:cover;border-radius:inherit">`
      : escapeHtml(name.slice(0, 1).toUpperCase());
  }

  function clearSession() {
    state.token = "";
    state.user = null;
    sessionStorage.removeItem("token");
  }

  async function sendCode() {
    const phone = $("#phoneInput").value.trim();
    if (!/^1\d{10}$/.test(phone)) {
      showToast("请输入 11 位手机号");
      return;
    }
    const button = $("#sendCodeBtn");
    button.disabled = true;
    try {
      await request(`/user/code?phone=${encodeURIComponent(phone)}`, { method: "POST" });
      let seconds = 60;
      button.textContent = `${seconds}s`;
      const timer = setInterval(() => {
        seconds -= 1;
        button.textContent = `${seconds}s`;
        if (seconds <= 0) {
          clearInterval(timer);
          button.disabled = false;
          button.textContent = "获取验证码";
        }
      }, 1000);
      $("#loginHint").textContent = "验证码已生成，请在启动后端服务的控制台查看。";
      showToast("验证码已发送");
    } catch (error) {
      button.disabled = false;
      showToast(error.message);
    }
  }

  async function login() {
    const phone = $("#phoneInput").value.trim();
    const code = $("#codeInput").value.trim();
    const password = $("#loginPasswordInput").value;
    if (!phone || (state.loginMode === "code" ? !code : !password)) {
      showToast(state.loginMode === "code" ? "请输入手机号和验证码" : "请输入手机号和密码");
      return;
    }
    const button = $("#loginBtn");
    button.disabled = true;
    button.textContent = "正在登录…";
    try {
      const payload = await request("/user/login", {
        method: "POST",
        body: JSON.stringify(state.loginMode === "code" ? { phone, code } : { phone, password })
      });
      state.token = payload.data;
      sessionStorage.setItem("token", state.token);
      const me = await request("/user/me");
      state.user = me.data;
      enterApp();
      await Promise.all([loadCampus(), loadTasks(), loadMine()]);
    } catch (error) {
      showToast(error.message);
    } finally {
      button.disabled = false;
      button.textContent = "进入任务台";
    }
  }

  function toggleLoginMode() {
    state.loginMode = state.loginMode === "code" ? "password" : "code";
    const passwordMode = state.loginMode === "password";
    $("#codeField").classList.toggle("hidden", passwordMode);
    $("#passwordField").classList.toggle("hidden", !passwordMode);
    $("#loginModeBtn").textContent = passwordMode ? "使用验证码登录" : "使用密码登录";
    $("#loginHint").textContent = passwordMode ? "登录密码可在个人主页设置或修改。" : "演示环境会把验证码输出到后端控制台。";
  }

  async function loadTasks() {
    taskGrid.innerHTML = skeletonCards(6);
    try {
      const query = new URLSearchParams({
        page: state.page,
        pageSize: state.pageSize
      });
      const payload = await request(`/task/page?${query}`);
      state.tasks = payload.data || [];
      $("#totalTasks").textContent = payload.total ?? state.tasks.length;
      renderTaskGrid(taskGrid, state.tasks, "taskEmpty");
    } catch (error) {
      taskGrid.innerHTML = "";
      $("#taskEmpty").classList.remove("hidden");
      showToast(error.message);
    }
  }

  async function loadMine() {
    if (!state.user) return;
    mineGrid.innerHTML = skeletonCards(3);
    try {
      const query = new URLSearchParams({
        role: state.mineRole,
        page: 1,
        pageSize: 24
      });
      const payload = await request(`/task/mine?${query}`);
      state.mineTasks = payload.data || [];
      renderTaskGrid(mineGrid, state.mineTasks, "mineEmpty");
    } catch (error) {
      mineGrid.innerHTML = "";
      $("#mineEmpty").classList.remove("hidden");
    }
  }

  async function loadCampus() {
    $("#campusFeed").innerHTML = skeletonCards(3);
    try {
      const query = new URLSearchParams({
        page: state.campusPage,
        pageSize: 10,
        category: state.campusCategory
      });
      const [feed, hot] = await Promise.all([
        request(`/campus/post/page?${query}`),
        request("/campus/post/hot?limit=10")
      ]);
      state.campusPosts = feed.data || [];
      state.hotPosts = hot.data || [];
      renderCampusFeed();
      renderHotPosts();
    } catch (error) {
      $("#campusFeed").innerHTML = "";
      $("#campusEmpty").classList.remove("hidden");
      showToast(error.message);
    }
  }

  function renderCampusFeed() {
    const feed = $("#campusFeed");
    $("#campusEmpty").classList.toggle("hidden", state.campusPosts.length > 0);
    feed.innerHTML = state.campusPosts.map(postCard).join("");
  }

  function renderHotPosts() {
    $("#hotPosts").innerHTML = state.hotPosts.map((post, index) => `
      <button class="hot-item" data-post-id="${post.id}">
        <span class="hot-rank">${String(index + 1).padStart(2, "0")}</span>
        <span class="hot-copy"><strong>${escapeHtml(post.title)}</strong><span>♡ ${numberValue(post.likeCount)} · 评论 ${numberValue(post.commentCount)}</span></span>
      </button>`).join("") || `<div style="padding:18px 0;color:rgba(255,255,255,.5);font-size:12px">今天还没有热帖</div>`;
  }

  function postCard(post) {
    const images = splitImages(post.images);
    return `
      <article class="post-card" data-post-id="${post.id}">
        <div class="post-head">
          <button class="post-avatar" type="button" data-user-id="${post.userId}">${post.userIcon ? `<img src="${escapeHtml(post.userIcon)}" alt="">` : escapeHtml((post.userName || "校").slice(0,1))}</button>
          <div class="post-author"><strong>${escapeHtml(post.userName || "校园用户")}</strong><span>${formatRelativeTime(post.createTime)}</span></div>
          <span class="post-category">${campusCategoryMap[post.category] || post.category}</span>
        </div>
        <h3>${escapeHtml(post.title)}</h3>
        <div class="post-content">${escapeHtml(post.content)}</div>
        ${images.length ? `<div class="post-images">${images.slice(0,3).map(src => `<img src="${escapeHtml(src)}" alt="校园帖子图片">`).join("")}</div>` : ""}
        <div class="post-actions">
          <button class="${post.liked ? "liked" : ""}" data-like-post="${post.id}">${post.liked ? "♥" : "♡"} 点赞 ${numberValue(post.likeCount)}</button>
          <button data-post-id="${post.id}">评论 ${numberValue(post.commentCount)}</button>
          <button data-post-id="${post.id}">查看详情</button>
        </div>
      </article>`;
  }

  async function openPost(id) {
    try {
      const payload = await request(`/campus/post/${id}`);
      state.currentPost = payload.data.post;
      state.postComments = payload.data.comments || [];
      postDrawerBackdrop.classList.remove("hidden");
      renderPostDetail();
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderPostDetail() {
    const post = state.currentPost;
    if (!post) return;
    const images = splitImages(post.images);
    postDetailContent.innerHTML = `
      <section class="detail-hero">
        <div class="post-detail-author">
          <button class="post-avatar" type="button" data-user-id="${post.userId}">${post.userIcon ? `<img src="${escapeHtml(post.userIcon)}" alt="">` : escapeHtml((post.userName || "校").slice(0,1))}</button>
          <div class="post-author"><strong>${escapeHtml(post.userName || "校园用户")}</strong><span>${formatDateTime(post.createTime)}</span></div>
          <span class="post-category">${campusCategoryMap[post.category] || post.category}</span>
        </div>
        <h2>${escapeHtml(post.title)}</h2>
        <p style="color:#344054;white-space:pre-wrap">${escapeHtml(post.content)}</p>
        ${images.length ? `<div class="post-detail-images">${images.map(src => `<img src="${escapeHtml(src)}" alt="校园帖子图片">`).join("")}</div>` : ""}
        <div class="post-actions">
          <button class="${post.liked ? "liked" : ""}" data-like-post="${post.id}">${post.liked ? "♥" : "♡"} 点赞 ${numberValue(post.likeCount)}</button>
        </div>
      </section>
      <section class="timeline">
        <h3>评论 ${numberValue(post.commentCount)}</h3>
        <div class="comment-list">
          ${state.postComments.length ? state.postComments.map(commentRow).join("") : `<p class="muted">还没有评论，来说两句吧。</p>`}
        </div>
        <div class="comment-form">
          <input id="commentInput" maxlength="1000" placeholder="写下你的评论…">
          <button class="primary-button" id="commentSubmit" type="button">发送</button>
        </div>
      </section>`;
  }

  function commentRow(comment) {
    return `
      <div class="comment-item">
        <button class="comment-avatar" type="button" data-user-id="${comment.userId}">${comment.userIcon ? `<img src="${escapeHtml(comment.userIcon)}" alt="">` : escapeHtml((comment.userName || "校").slice(0,1))}</button>
        <div class="comment-body"><strong>${escapeHtml(comment.userName || "校园用户")}</strong><p>${escapeHtml(comment.content)}</p></div>
      </div>`;
  }

  async function createPost(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const submitButton = form.querySelector("button[type='submit']");
    const idempotencyKey = form.dataset.idempotencyKey || createIdempotencyKey();
    form.dataset.idempotencyKey = idempotencyKey;
    const data = Object.fromEntries(new FormData(form).entries());
    data.category = Number(data.category);
    data.images = [data.images, ...state.pendingPostImages].filter(Boolean).join(",");
    if (submitButton) submitButton.disabled = true;
    try {
      await request("/campus/post", {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(data)
      });
      form.reset();
      state.pendingPostImages = [];
      $("#postImagePreview").innerHTML = "";
      $("#postImageUploadHint").textContent = "最多 9 张";
      closePostModal();
      state.campusPage = 1;
      await loadCampus();
      showToast("校园内容已发布");
    } catch (error) {
      showToast(error.message);
    } finally {
      if (submitButton) submitButton.disabled = false;
    }
  }

  async function togglePostLike(id) {
    try {
      const payload = await request(`/campus/post/${id}/like`, { method: "POST" });
      state.campusPosts = state.campusPosts.map(post => sameId(post.id, id) ? payload.data : post);
      state.hotPosts = state.hotPosts.map(post => sameId(post.id, id) ? payload.data : post);
      if (state.currentPost && sameId(state.currentPost.id, id)) {
        state.currentPost = payload.data;
        renderPostDetail();
      }
      renderCampusFeed();
      renderHotPosts();
    } catch (error) {
      showToast(error.message);
    }
  }

  async function submitComment() {
    const input = $("#commentInput");
    const content = input?.value?.trim();
    if (!content || !state.currentPost) return;
    try {
      const payload = await request(`/campus/post/${state.currentPost.id}/comments`, {
        method: "POST",
        body: JSON.stringify({ content })
      });
      state.postComments.push(payload.data);
      state.currentPost.commentCount = Number(state.currentPost.commentCount || 0) + 1;
      state.campusPosts = state.campusPosts.map(post => sameId(post.id, state.currentPost.id)
        ? { ...post, commentCount: state.currentPost.commentCount } : post);
      renderPostDetail();
      renderCampusFeed();
      showToast("评论已发送");
    } catch (error) {
      showToast(error.message);
    }
  }

  async function loadShops() {
    try {
      if (!state.shopTypes.length) {
        const typePayload = await request("/shop-type/list");
        state.shopTypes = typePayload.data || [];
        state.shopTypeId = state.shopTypes[0]?.id || null;
        renderShopTypes();
      }
      if (!state.shopTypeId) {
        state.shops = [];
        renderShops();
        return;
      }
      const payload = await request(`/shop/of/type?typeId=${state.shopTypeId}&current=1`);
      state.shops = payload.data || [];
      renderShops();
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderShopTypes() {
    $("#shopTypeTabs").innerHTML = state.shopTypes.map(type => `
      <button class="${Number(type.id) === Number(state.shopTypeId) ? "active" : ""}" data-shop-type="${type.id}">${escapeHtml(type.name)}</button>
    `).join("");
  }

  function renderShops() {
    $("#shopEmpty").classList.toggle("hidden", state.shops.length > 0);
    $("#shopGrid").innerHTML = state.shops.map(shop => {
      const cover = splitImages(shop.images)[0] || "";
      return `
        <article class="shop-card" data-shop-id="${shop.id}">
          ${cover ? `<img class="shop-cover" src="${escapeHtml(cover)}" alt="${escapeHtml(shop.name)}">` : `<div class="shop-cover"></div>`}
          <div class="shop-body">
            <h3>${escapeHtml(shop.name)}</h3>
            <p>${escapeHtml(shop.address || shop.area || "校园周边")}</p>
            <div class="shop-meta"><span class="shop-score">★ ${(Number(shop.score || 0) / 10).toFixed(1)}</span><span>人均 ¥${numberValue(shop.avgPrice)}</span><span>已售 ${numberValue(shop.sold)}</span></div>
          </div>
        </article>`;
    }).join("");
  }

  async function openShop(id) {
    try {
      const [shop, vouchers, notes] = await Promise.all([
        request(`/shop/${id}`),
        request(`/voucher/list/${id}`),
        request(`/blog/of/shop?shopId=${id}&current=1`)
      ]);
      state.currentShop = shop.data;
      state.shopVouchers = vouchers.data || [];
      state.shopNotes = notes.data || [];
      state.reviewComments = {};
      shopDrawerBackdrop.classList.remove("hidden");
      renderShopDetail();
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderShopDetail() {
    const shop = state.currentShop;
    if (!shop) return;
    const images = splitImages(shop.images);
    shopDetailContent.innerHTML = `
      ${images.length ? `<img class="shop-detail-cover" src="${escapeHtml(images[0])}" alt="${escapeHtml(shop.name)}">` : ""}
      <section class="shop-detail-head">
        <span class="post-category">周边好店</span>
        <h2>${escapeHtml(shop.name)}</h2>
        <div class="shop-detail-meta">
          <span class="shop-score">★ ${(Number(shop.score || 0) / 10).toFixed(1)}</span>
          <span>人均 ¥${numberValue(shop.avgPrice)}</span>
          <span>已售 ${numberValue(shop.sold)}</span>
          <span>${escapeHtml(shop.openHours || "营业时间待更新")}</span>
        </div>
        <p class="muted">${escapeHtml(shop.address || shop.area || "")}</p>
      </section>
      <section class="shop-section">
        <h3>优惠券</h3>
        <div class="voucher-grid">
          ${state.shopVouchers.length ? state.shopVouchers.map(voucher => `
            <div class="voucher-card">
              <div><strong>${escapeHtml(voucher.title || "店铺优惠券")}</strong><p>${escapeHtml(voucher.subTitle || voucher.rules || "到店可用")} · 剩余 ${numberValue(voucher.stock)} 张</p></div>
              ${Number(voucher.type) === 1 ? `<button class="voucher-buy" data-seckill-voucher="${voucher.id}">抢购</button>` : `<span class="muted">到店使用</span>`}
            </div>`).join("") : `<p class="muted">暂无优惠券。</p>`}
        </div>
      </section>
      <section class="shop-section">
        <div class="panel-head"><h3>周边点评 · 探店笔记</h3><button class="ghost-button" data-open-review type="button">写探店笔记</button></div>
        <div class="review-list">
          ${state.shopNotes.length ? state.shopNotes.map(renderShopNote).join("") : `<p class="muted">还没有探店笔记，欢迎发布第一篇。</p>`}
        </div>
      </section>`;
  }

  function renderShopNote(note) {
    const images = splitImages(note.images);
    const comments = state.reviewComments[note.id];
    return `
      <article class="review-card" data-review-note="${note.id}">
        <h4>${escapeHtml(note.title || "探店笔记")}</h4>
        <div class="muted" style="font-size:11px">${escapeHtml(note.name || "校园用户")} · ${formatRelativeTime(note.createTime)}</div>
        <p>${escapeHtml(stripHtml(note.content || ""))}</p>
        ${images.length ? `<div class="review-imgs">${images.slice(0,3).map(src => `<img src="${escapeHtml(src)}" alt="探店图片">`).join("")}</div>` : ""}
        <div class="review-actions">
          <button data-note-like="${note.id}">${note.isLike ? "♥" : "♡"} 点赞 ${numberValue(note.liked)}</button>
          <button data-note-comments="${note.id}">评论 ${numberValue(note.comments)}</button>
        </div>
        ${comments ? `<div class="review-comments">
          ${comments.map(comment => `<div class="review-comment"><strong>${escapeHtml(comment.userName || "校园用户")}</strong>${escapeHtml(comment.content)}</div>`).join("") || `<div class="muted">还没有评论。</div>`}
          <div class="review-comment-form">
            <input id="blog-comment-${note.id}" placeholder="写下你的点评…">
            <button class="ghost-button" data-submit-blog-comment="${note.id}" type="button">发送</button>
          </div>
        </div>` : ""}
      </article>`;
  }

  async function toggleReviewComments(noteId) {
    if (state.reviewComments[noteId]) {
      delete state.reviewComments[noteId];
      renderShopDetail();
      return;
    }
    try {
      const payload = await request(`/blog/${noteId}/comments`);
      state.reviewComments[noteId] = payload.data || [];
      renderShopDetail();
      setTimeout(() => document.getElementById(`blog-comment-${noteId}`)?.focus(), 0);
    } catch (error) {
      showToast(error.message);
    }
  }

  async function submitReviewComment(noteId) {
    const input = document.getElementById(`blog-comment-${noteId}`);
    const content = input?.value?.trim();
    if (!content) return;
    try {
      await request(`/blog/${noteId}/comments`, {
        method: "POST",
        body: JSON.stringify({ content })
      });
      const payload = await request(`/blog/${noteId}/comments`);
      state.reviewComments[noteId] = payload.data || [];
      renderShopDetail();
      showToast("点评已发布");
    } catch (error) {
      showToast(error.message);
    }
  }

  async function likeShopNote(noteId) {
    try {
      await request(`/blog/like/${noteId}`, { method: "PUT" });
      const payload = await request(`/blog/${noteId}`);
      state.shopNotes = state.shopNotes.map(note => Number(note.id) === Number(noteId) ? payload.data : note);
      renderShopDetail();
    } catch (error) {
      showToast(error.message);
    }
  }

  async function seckillVoucher(voucherId, button) {
    const idempotencyKey = button?.dataset.idempotencyKey || createIdempotencyKey();
    if (button) {
      button.dataset.idempotencyKey = idempotencyKey;
      button.disabled = true;
    }
    try {
      const payload = await request(`/voucher-order/seckill/${voucherId}`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey }
      });
      showToast(`抢购成功，订单号：${payload.data}`);
    } catch (error) {
      showToast(error.message);
    } finally {
      if (button) button.disabled = false;
    }
  }

  async function loadProfile() {
    try {
      const [
        profilePayload,
        postsPayload,
        blogsPayload,
        followingPayload,
        followingPostsPayload,
        followingTasksPayload
      ] = await Promise.all([
        request("/user/me"),
        request("/campus/post/mine?page=1&pageSize=10"),
        request("/blog/of/me?current=1"),
        request("/follow/following"),
        request("/campus/post/follow?page=1&pageSize=10"),
        request("/task/of/follow?page=1&pageSize=12")
      ]);
      state.user = profilePayload.data;
      const profile = state.user;
      const name = profile.nickName || "校园用户";
      $("#profileDisplayName").textContent = name;
      $("#profileBio").textContent = profile.introduce || "还没有填写个人介绍。";
      $("#profilePostCount").textContent = numberValue(postsPayload.total);
      $("#profileNoteCount").textContent = numberValue((blogsPayload.data || []).length);
      $("#profileFollowee").textContent = numberValue(profile.followee);
      $("#profileFans").textContent = numberValue(profile.fans);
      state.followingUsers = followingPayload.data || [];
      state.followingPosts = followingPostsPayload.data || [];
      state.followingTasks = followingTasksPayload.data || [];
      const avatar = $("#profileAvatarLarge");
      avatar.innerHTML = profile.icon ? `<img src="${escapeHtml(profile.icon)}" alt="头像">` : escapeHtml(name.slice(0,1));
      const form = $("#profileForm");
      form.nickName.value = profile.nickName || "";
      form.city.value = profile.city || "";
      form.introduce.value = profile.introduce || "";
      $("#myPostSummary").textContent = `共 ${numberValue(postsPayload.total)} 条`;
      $("#myPostsList").innerHTML = (postsPayload.data || []).map(post => `
        <button class="mini-content-item" data-post-id="${post.id}">
          <strong>${escapeHtml(post.title)}</strong>
          <span>${campusCategoryMap[post.category] || post.category} · ${formatRelativeTime(post.createTime)}</span>
        </button>`).join("") || `<p class="muted">还没有发布论坛内容。</p>`;
      $("#myBlogsList").innerHTML = (blogsPayload.data || []).map(blog => `
        <button class="mini-content-item" data-profile-blog-shop="${blog.shopId}">
          <strong>${escapeHtml(blog.title || "探店笔记")}</strong>
          <span>探店笔记 · 点赞 ${numberValue(blog.liked)} · 评论 ${numberValue(blog.comments)}</span>
        </button>`).join("") || `<p class="muted">还没有发布探店笔记。</p>`;
      renderFollowingUsers();
      renderFollowingPosts();
      renderFollowingTasks();
      $("#userName").textContent = name;
      $("#userAvatar").innerHTML = profile.icon
        ? `<img src="${escapeHtml(profile.icon)}" alt="头像" style="width:100%;height:100%;object-fit:cover;border-radius:inherit">`
        : escapeHtml(name.slice(0,1).toUpperCase());
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderFollowingUsers() {
    const users = state.followingUsers;
    $("#followingSummary").textContent = `${numberValue(users.length)} 位`;
    $("#followingUserList").innerHTML = users.map(user => {
      const name = user.nickName || "校园用户";
      return `
        <button class="follow-user-card" type="button" data-user-id="${user.id}">
          <span class="follow-user-avatar">${user.icon ? `<img src="${escapeHtml(user.icon)}" alt="">` : escapeHtml(name.slice(0, 1))}</span>
          <span class="follow-user-copy">
            <strong>${escapeHtml(name)}</strong>
            <small>${escapeHtml(user.city || "校园")}</small>
            <span>${escapeHtml(user.introduce || "这个同学还没有填写简介。")}</span>
          </span>
        </button>`;
    }).join("") || `<div class="empty-inline">还没有关注同学，可以在论坛点击头像关注。</div>`;
  }

  function renderFollowingPosts() {
    const container = $("#followingPostList");
    container.innerHTML = state.followingPosts.map(postCard).join("")
      || `<div class="empty-inline">关注同学后，他们发布的帖子会出现在这里。</div>`;
  }

  function renderFollowingTasks() {
    const container = $("#followingTaskGrid");
    container.innerHTML = state.followingTasks.map(task => taskCard(task, true)).join("")
      || `<div class="empty-inline">关注的人暂时没有待领取任务。</div>`;
  }

  async function openUserProfile(userId) {
    try {
      const payload = await request(`/follow/profile/${userId}`);
      state.currentUserProfile = payload.data;
      renderUserProfile(payload.data);
      userProfileBackdrop.classList.remove("hidden");
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderUserProfile(profile) {
    const name = profile.nickName || "校园用户";
    const isSelf = String(profile.id) === String(state.user?.id);
    const relation = profile.mutualFollow ? "互相关注" : profile.followed ? "已关注" : "未关注";
    const commonUsers = profile.commonFollows || [];
    userProfileContent.innerHTML = `
      <div class="public-profile-head">
        <div class="public-profile-avatar">${profile.icon ? `<img src="${escapeHtml(profile.icon)}" alt="">` : escapeHtml(name.slice(0, 1))}</div>
        <div class="public-profile-copy">
          <span class="status-pill ${profile.mutualFollow ? "success" : "waiting"}">${relation}</span>
          <h3>${escapeHtml(name)}</h3>
          <p>${escapeHtml(profile.introduce || "这个同学还没有填写个人简介。")}</p>
          <span class="public-profile-city">${escapeHtml(profile.city || "城市未填写")}</span>
        </div>
      </div>
      <div class="public-profile-stats">
        <div><strong>${numberValue(profile.followee)}</strong><span>关注</span></div>
        <div><strong>${numberValue(profile.fans)}</strong><span>粉丝</span></div>
        <div><strong>${numberValue(commonUsers.length)}</strong><span>共同关注</span></div>
      </div>
      <section class="common-follow-section">
        <div class="panel-head"><h3>共同关注</h3><span>${numberValue(commonUsers.length)} 位</span></div>
        <div class="common-follow-list">
          ${commonUsers.map(user => `<span class="common-follow-chip">${user.icon ? `<img src="${escapeHtml(user.icon)}" alt="">` : escapeHtml((user.nickName || "校").slice(0, 1))}<b>${escapeHtml(user.nickName || "校园用户")}</b></span>`).join("") || `<span class="muted">暂时没有共同关注。</span>`}
        </div>
      </section>
      ${isSelf ? "" : `<button class="primary-button wide" type="button" data-follow-user="${profile.id}" data-followed="${profile.followed}">${profile.followed ? "取消关注" : "关注这位同学"}</button>`}`;
  }

  async function toggleUserFollow(userId, followed) {
    try {
      await request(`/follow/${userId}/${!followed}`, { method: "PUT" });
      await openUserProfile(userId);
      await loadProfile();
      showToast(followed ? "已取消关注" : "关注成功");
    } catch (error) {
      showToast(error.message);
    }
  }

  async function claimFollowedTask(taskId, button) {
    const idempotencyKey = button?.dataset.idempotencyKey || createIdempotencyKey();
    if (button) {
      button.dataset.idempotencyKey = idempotencyKey;
      button.disabled = true;
    }
    try {
      await request(`/task/${taskId}/claim`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify({})
      });
      showToast("任务领取成功");
      await Promise.all([loadProfile(), loadTasks()]);
    } catch (error) {
      showToast(error.message);
    } finally {
      if (button) button.disabled = false;
    }
  }

  async function saveProfile(event) {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(event.currentTarget).entries());
    try {
      const payload = await request("/user/profile", {
        method: "PUT",
        body: JSON.stringify(data)
      });
      state.user = payload.data;
      showToast("个人资料已更新");
      await loadProfile();
    } catch (error) {
      showToast(error.message);
    }
  }

  async function updatePassword(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = Object.fromEntries(new FormData(form).entries());
    try {
      await request("/user/password", {
        method: "PUT",
        body: JSON.stringify(data)
      });
      form.reset();
      showToast("密码已更新");
    } catch (error) {
      showToast(error.message);
    }
  }

  async function uploadAvatar(file) {
    if (!file) return;
    const formData = new FormData();
    formData.append("file", file);
    $("#avatarUploadHint").textContent = "上传中…";
    try {
      const response = await fetch(`${API}/upload/image`, {
        method: "POST",
        headers: { authorization: state.token },
        body: formData
      });
      const payload = await response.json();
      if (!payload.success) throw new Error(payload.errorMsg || "头像上传失败");
      const icon = `/imgs${payload.data}`;
      const updated = await request("/user/profile", {
        method: "PUT",
        body: JSON.stringify({ icon })
      });
      state.user = updated.data;
      $("#avatarUploadHint").textContent = "本地头像已更新";
      await loadProfile();
    } catch (error) {
      $("#avatarUploadHint").textContent = "上传失败";
      showToast(error.message);
    }
  }

  /**
   * 将选择的本地图片逐张上传，并返回 nginx 可访问的图片地址。
   */
  async function uploadLocalImages(files, target) {
    const available = Math.max(0, 9 - target.length);
    const selected = [...files].slice(0, available);
    for (const file of selected) {
      const formData = new FormData();
      formData.append("file", file);
      const response = await fetch(`${API}/upload/image`, {
        method: "POST",
        headers: { authorization: state.token },
        body: formData
      });
      const payload = await response.json();
      if (!payload.success) throw new Error(payload.errorMsg || "图片上传失败");
      target.push(`/imgs${payload.data}`);
    }
    return target;
  }

  /**
   * 处理论坛帖子图片上传并刷新预览。
   */
  async function uploadPostImages(files) {
    try {
      $("#postImageUploadHint").textContent = "上传中…";
      await uploadLocalImages(files, state.pendingPostImages);
      $("#postImageUploadHint").textContent = `已上传 ${state.pendingPostImages.length} 张`;
      $("#postImagePreview").innerHTML = state.pendingPostImages.map(src => `<img src="${escapeHtml(src)}" alt="待发布图片">`).join("");
    } catch (error) {
      showToast(error.message);
    }
  }

  /**
   * 处理探店笔记图片上传并刷新预览。
   */
  async function uploadReviewImages(files) {
    try {
      $("#reviewImageUploadHint").textContent = "上传中…";
      await uploadLocalImages(files, state.pendingReviewImages);
      $("#reviewImageUploadHint").textContent = `已上传 ${state.pendingReviewImages.length} 张`;
      $("#reviewImagePreview").innerHTML = state.pendingReviewImages.map(src => `<img src="${escapeHtml(src)}" alt="探店图片">`).join("");
    } catch (error) {
      showToast(error.message);
    }
  }

  function openReviewModal() {
    state.pendingReviewImages = [];
    const form = $("#reviewForm");
    form.reset();
    form.dataset.idempotencyKey = createIdempotencyKey();
    $("#reviewImagePreview").innerHTML = "";
    $("#reviewImageUploadHint").textContent = "最多 9 张";
    reviewModalBackdrop.classList.remove("hidden");
  }

  function closeReviewModal() {
    reviewModalBackdrop.classList.add("hidden");
  }

  function closeUserProfile() {
    userProfileBackdrop.classList.add("hidden");
    state.currentUserProfile = null;
  }

  /**
   * 为当前店铺发布探店笔记，并刷新店铺详情中的笔记列表。
   */
  async function createShopReview(event) {
    event.preventDefault();
    if (!state.currentShop) return;
    const form = event.currentTarget;
    const submitButton = form.querySelector("button[type='submit']");
    const idempotencyKey = form.dataset.idempotencyKey || createIdempotencyKey();
    form.dataset.idempotencyKey = idempotencyKey;
    const data = Object.fromEntries(new FormData(form).entries());
    data.shopId = state.currentShop.id;
    data.images = state.pendingReviewImages.join(",");
    if (submitButton) submitButton.disabled = true;
    try {
      await request("/blog", {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(data)
      });
      closeReviewModal();
      showToast("探店笔记已发布");
      await openShop(state.currentShop.id);
    } catch (error) {
      showToast(error.message);
    } finally {
      if (submitButton) submitButton.disabled = false;
    }
  }


  function renderTaskGrid(container, tasks, emptyId) {
    const empty = document.getElementById(emptyId);
    empty.classList.toggle("hidden", tasks.length > 0);
    container.innerHTML = tasks.map(task => taskCard(task)).join("");
  }

  function taskCard(task, showFollowClaim = false) {
    const status = statusMap[task.status] || { label: task.status, className: "" };
    return `
      <article class="task-card" data-task-id="${task.id}" tabindex="0">
        <div class="task-top">
          <span class="status-pill ${status.className}">${status.label}</span>
          <span class="task-type">${typeMap[task.type] || task.type || "其他任务"}</span>
        </div>
        <h3>${escapeHtml(task.title)}</h3>
        <p>${escapeHtml(task.description || "发布者暂未补充任务描述。")}</p>
        <div class="task-owner">领取后需在 ${numberValue(task.durationMinutes)} 分钟内完成</div>
        ${showFollowClaim ? `<button class="follow-task-claim" type="button" data-claim-followed-task="${task.id}">直接领取</button>` : ""}
        <div class="task-meta">
          <span class="task-reward">¥${Number(task.reward || 0).toFixed(2)}</span>
          <span class="task-deadline"><span>${escapeHtml(task.location || "地点待沟通")}</span><span>${formatDeadline(task.deadline)}</span></span>
        </div>
      </article>`;
  }

  async function openTask(id) {
    try {
      const payload = await request(`/task/${id}`);
      state.currentTask = payload.data;
      drawerBackdrop.classList.remove("hidden");
      renderDetail();
    } catch (error) {
      showToast(error.message);
    }
  }

  function renderDetail() {
    const task = state.currentTask;
    if (!task) return;
    const status = statusMap[task.status] || { label: task.status, className: "" };
    const isPublisher = String(task.publisherId) === String(state.user?.id);
    let actions = [];
    if (Number(task.status) === 0 && !isPublisher) {
      actions = ["CLAIM"];
    } else if (Number(task.status) === 1 && !isPublisher) {
      actions = ["COMPLETE", "CANCEL"];
    } else if (Number(task.status) === 4 && isPublisher) {
      actions = ["VERIFY"];
    }
    const actionButtons = actions.map(action => {
      const item = actionMap[action];
      return item ? `<button type="button" data-task-action="${action}">${item.label}</button>` : "";
    }).join("");
    detailContent.innerHTML = `
      <section class="detail-hero">
        <span class="status-pill ${status.className}">${status.label}</span>
        <h2>${escapeHtml(task.title)}</h2>
        <p>${escapeHtml(task.description || "发布者暂未补充任务描述。")}</p>
        <div class="detail-grid">
          <div class="detail-item"><span>任务报酬</span><strong>¥${Number(task.reward || 0).toFixed(2)}</strong></div>
          <div class="detail-item"><span>任务类型</span><strong>${typeMap[task.type] || task.type || "其他"}</strong></div>
          <div class="detail-item"><span>任务地点</span><strong>${escapeHtml(task.location || "待沟通")}</strong></div>
          <div class="detail-item"><span>任务完成时间</span><strong>${formatDateTime(task.deadline) || "未设置"}</strong></div>
          <div class="detail-item"><span>进行时间</span><strong>${numberValue(task.durationMinutes)} 分钟</strong></div>
        </div>
      </section>
      <section class="action-panel">
        <h3>下一步操作</h3>
        <p>领取人提交后进入核验中；发布人核验通过后任务才完成，24 小时未核验会自动通过。</p>
        ${actions.length ? `
          <div class="action-buttons">${actionButtons}</div>
        ` : `<p style="margin-top:14px">当前身份没有可执行的后续动作。</p>`}
      </section>`;
  }

  async function executeAction(action, button) {
    const task = state.currentTask;
    const config = actionMap[action];
    if (!task || !config) return;
    if (action === "CANCEL" && !window.confirm("取消后任务会重新回到任务大厅，确认取消吗？")) return;
    const idempotencyKey = button?.dataset.idempotencyKey || createIdempotencyKey();
    if (button) {
      button.dataset.idempotencyKey = idempotencyKey;
      button.disabled = true;
    }
    try {
      const payload = await request(`/task/${task.id}/${config.path}`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify({})
      });
      state.currentTask = payload.data;
      renderDetail();
      showToast("操作成功");
      await Promise.all([loadTasks(), loadMine()]);
    } catch (error) {
      showToast(error.message);
      if (/状态|刷新|领取/.test(error.message)) {
        await openTask(task.id);
      }
    } finally {
      if (button) button.disabled = false;
    }
  }

  async function createTask(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const submitButton = form.querySelector("button[type='submit']");
    const idempotencyKey = form.dataset.idempotencyKey || createIdempotencyKey();
    form.dataset.idempotencyKey = idempotencyKey;
    const data = Object.fromEntries(new FormData(form).entries());
    if (data.deadline) data.deadline = `${data.deadline}:00`;
    data.reward = Number(data.reward);
    data.durationMinutes = Number(data.durationMinutes);
    if (submitButton) submitButton.disabled = true;
    try {
      await request("/task", {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(data)
      });
      form.reset();
      delete form.dataset.idempotencyKey;
      closeModal();
      showToast("任务已发布");
      state.page = 1;
      await Promise.all([loadTasks(), loadMine()]);
    } catch (error) {
      showToast(error.message);
    } finally {
      if (submitButton) submitButton.disabled = false;
    }
  }

  function switchView(view) {
    state.view = view;
    ["campus", "explore", "shops", "mine"].forEach(name => {
      const section = $(`#${name}View`);
      if (section) section.classList.toggle("hidden", name !== view);
    });
    $("#pageTitle").textContent = ({ campus: "校园论坛", explore: "任务大厅", shops: "周边店铺", mine: "个人主页" })[view] || "校园论坛";
    $$(".nav-item").forEach(item => item.classList.toggle("active", item.dataset.view === view));
    if (view === "campus") loadCampus();
    if (view === "shops") loadShops();
    if (view === "mine") Promise.all([loadProfile(), loadMine()]);
  }

  function openModal() {
    const deadline = $("#createForm [name=deadline]");
    const date = new Date(Date.now() + 24 * 60 * 60 * 1000);
    deadline.min = toLocalInputValue(new Date());
    deadline.value = toLocalInputValue(date);
    $("#createForm").dataset.idempotencyKey = createIdempotencyKey();
    modalBackdrop.classList.remove("hidden");
  }

  function closeModal() {
    modalBackdrop.classList.add("hidden");
  }

  function closeDrawer() {
    drawerBackdrop.classList.add("hidden");
    state.currentTask = null;
  }

  function openPostModal() {
    $("#postForm").dataset.idempotencyKey = createIdempotencyKey();
    postModalBackdrop.classList.remove("hidden");
  }

  function closePostModal() {
    postModalBackdrop.classList.add("hidden");
  }

  function closePostDrawer() {
    postDrawerBackdrop.classList.add("hidden");
    state.currentPost = null;
  }

  function closeShopDrawer() {
    shopDrawerBackdrop.classList.add("hidden");
    state.currentShop = null;
  }

  function bindEvents() {
    $("#sendCodeBtn").addEventListener("click", sendCode);
    $("#loginBtn").addEventListener("click", login);
    $("#loginModeBtn").addEventListener("click", toggleLoginMode);
    $("#codeInput").addEventListener("keydown", event => { if (event.key === "Enter") login(); });
    $("#loginPasswordInput").addEventListener("keydown", event => { if (event.key === "Enter") login(); });
    $("#logoutBtn").addEventListener("click", () => {
      clearSession();
      showLogin();
    });
    $("#publishButton").addEventListener("click", openModal);
    $("#mobilePublishButton").addEventListener("click", openModal);
    $("#createForm").addEventListener("submit", createTask);
    $("#openPostButton").addEventListener("click", openPostModal);
    $("#postForm").addEventListener("submit", createPost);
    $("#profileForm").addEventListener("submit", saveProfile);
    $("#passwordForm").addEventListener("submit", updatePassword);
    $("#avatarUploadBtn").addEventListener("click", () => $("#avatarFileInput").click());
    $("#avatarFileInput").addEventListener("change", event => uploadAvatar(event.target.files[0]));
    $("#postImageUploadBtn").addEventListener("click", () => $("#postImageFileInput").click());
    $("#postImageFileInput").addEventListener("change", event => uploadPostImages(event.target.files));
    $("#reviewImageUploadBtn").addEventListener("click", () => $("#reviewImageFileInput").click());
    $("#reviewImageFileInput").addEventListener("change", event => uploadReviewImages(event.target.files));
    $("#reviewForm").addEventListener("submit", createShopReview);
    $("#refreshButton").addEventListener("click", () => {
      if (state.view === "campus") loadCampus();
      else if (state.view === "shops") loadShops();
      else if (state.view === "mine") loadMine();
      else loadTasks();
    });
    $("#closeDrawer").addEventListener("click", closeDrawer);
    $("#refreshDetail").addEventListener("click", () => state.currentTask && openTask(state.currentTask.id));
    $("#closePostDrawer").addEventListener("click", closePostDrawer);
    $("#refreshPostDetail").addEventListener("click", () => state.currentPost && openPost(state.currentPost.id));
    $("#closeShopDrawer").addEventListener("click", closeShopDrawer);
    $("#refreshShopDetail").addEventListener("click", () => state.currentShop && openShop(state.currentShop.id));
    $$("[data-close-modal]").forEach(button => button.addEventListener("click", closeModal));
    $$("[data-close-post-modal]").forEach(button => button.addEventListener("click", closePostModal));
    $$("[data-close-review-modal]").forEach(button => button.addEventListener("click", closeReviewModal));
    $$("[data-close-user-profile]").forEach(button => button.addEventListener("click", closeUserProfile));
    modalBackdrop.addEventListener("click", event => { if (event.target === modalBackdrop) closeModal(); });
    drawerBackdrop.addEventListener("click", event => { if (event.target === drawerBackdrop) closeDrawer(); });
    postModalBackdrop.addEventListener("click", event => { if (event.target === postModalBackdrop) closePostModal(); });
    postDrawerBackdrop.addEventListener("click", event => { if (event.target === postDrawerBackdrop) closePostDrawer(); });
    shopDrawerBackdrop.addEventListener("click", event => { if (event.target === shopDrawerBackdrop) closeShopDrawer(); });
    reviewModalBackdrop.addEventListener("click", event => { if (event.target === reviewModalBackdrop) closeReviewModal(); });
    userProfileBackdrop.addEventListener("click", event => { if (event.target === userProfileBackdrop) closeUserProfile(); });
    $$(".nav-item").forEach(item => item.addEventListener("click", () => switchView(item.dataset.view)));
    $("#campusCategories").addEventListener("click", event => {
      const button = event.target.closest("button[data-category]");
      if (!button) return;
      state.campusCategory = Number(button.dataset.category);
      state.campusPage = 1;
      $$("#campusCategories button").forEach(item => item.classList.toggle("active", item === button));
      loadCampus();
    });
    $("#mineRoleTabs").addEventListener("click", event => {
      const button = event.target.closest("button[data-mine-role]");
      if (!button) return;
      state.mineRole = button.dataset.mineRole;
      $$("#mineRoleTabs button").forEach(item => item.classList.toggle("active", item === button));
      loadMine();
    });
    document.addEventListener("click", event => {
      const avatar = event.target.closest("[data-user-id]");
      if (avatar) {
        openUserProfile(avatar.dataset.userId);
        return;
      }
      const followUser = event.target.closest("[data-follow-user]");
      if (followUser) {
        toggleUserFollow(followUser.dataset.followUser, followUser.dataset.followed === "true");
        return;
      }
      const claimFollowed = event.target.closest("[data-claim-followed-task]");
      if (claimFollowed) {
        claimFollowedTask(claimFollowed.dataset.claimFollowedTask, claimFollowed);
        return;
      }
      const like = event.target.closest("[data-like-post]");
      if (like) {
        event.stopPropagation();
        togglePostLike(like.dataset.likePost);
        return;
      }
      const jump = event.target.closest("[data-view-jump]");
      if (jump) {
        switchView(jump.dataset.viewJump);
        return;
      }
      const shopType = event.target.closest("[data-shop-type]");
      if (shopType) {
        state.shopTypeId = shopType.dataset.shopType;
        renderShopTypes();
        loadShops();
        return;
      }
      const shopCard = event.target.closest("[data-shop-id]");
      if (shopCard) {
        openShop(shopCard.dataset.shopId);
        return;
      }
      const profileBlogShop = event.target.closest("[data-profile-blog-shop]");
      if (profileBlogShop) {
        openShop(profileBlogShop.dataset.profileBlogShop);
        return;
      }
      const noteLike = event.target.closest("[data-note-like]");
      if (noteLike) {
        likeShopNote(noteLike.dataset.noteLike);
        return;
      }
      const noteComments = event.target.closest("[data-note-comments]");
      if (noteComments) {
        toggleReviewComments(noteComments.dataset.noteComments);
        return;
      }
      const submitBlogComment = event.target.closest("[data-submit-blog-comment]");
      if (submitBlogComment) {
        submitReviewComment(submitBlogComment.dataset.submitBlogComment);
        return;
      }
      const voucher = event.target.closest("[data-seckill-voucher]");
      if (voucher) {
        seckillVoucher(voucher.dataset.seckillVoucher, voucher);
        return;
      }
      const openReview = event.target.closest("[data-open-review]");
      if (openReview) {
        openReviewModal();
        return;
      }
      const post = event.target.closest("[data-post-id]");
      if (post) {
        openPost(post.dataset.postId);
        return;
      }
      const commentButton = event.target.closest("#commentSubmit");
      if (commentButton) {
        submitComment();
        return;
      }
      const action = event.target.closest("[data-task-action]");
      if (action) {
        executeAction(action.dataset.taskAction, action);
        return;
      }
      const card = event.target.closest(".task-card");
      if (card) openTask(card.dataset.taskId);
    });
    document.addEventListener("keydown", event => {
      if (event.key === "Escape") {
        closeModal();
        closeDrawer();
        closePostModal();
        closePostDrawer();
        closeShopDrawer();
        closeReviewModal();
        closeUserProfile();
      }
    });
  }

  function showToast(message) {
    const toast = $("#toast");
    toast.textContent = message;
    toast.classList.remove("hidden");
    clearTimeout(showToast.timer);
    showToast.timer = setTimeout(() => toast.classList.add("hidden"), 2600);
  }

  function skeletonCards(count) {
    return Array.from({ length: count }, () => `
      <article class="task-card" style="opacity:.55">
        <div style="height:24px;width:72px;border-radius:99px;background:#eceff3"></div>
        <div style="height:25px;width:70%;border-radius:8px;background:#eceff3;margin-top:20px"></div>
        <div style="height:14px;width:94%;border-radius:8px;background:#f0f2f5;margin-top:14px"></div>
        <div style="height:14px;width:75%;border-radius:8px;background:#f0f2f5;margin-top:9px"></div>
      </article>`).join("");
  }

  function formatDeadline(value) {
    if (!value) return "完成时间未设置";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return value;
    return `${date.getMonth() + 1}月${date.getDate()}日 ${pad(date.getHours())}:${pad(date.getMinutes())} 前完成`;
  }

  function formatDateTime(value) {
    if (!value) return "";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return value;
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
  }

  function toLocalInputValue(date) {
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
  }

  function splitImages(value) {
    return String(value || "").split(",").map(item => item.trim()).filter(Boolean);
  }

  function numberValue(value) {
    return Number(value || 0).toLocaleString("zh-CN");
  }

  function stripHtml(value) {
    return String(value || "")
      .replace(/<br\s*\/?>/gi, "\n")
      .replace(/<[^>]+>/g, "")
      .replace(/&nbsp;/gi, " ");
  }

  function formatRelativeTime(value) {
    if (!value) return "刚刚";
    const time = new Date(value).getTime();
    if (Number.isNaN(time)) return value;
    const minutes = Math.max(0, Math.floor((Date.now() - time) / 60000));
    if (minutes < 1) return "刚刚";
    if (minutes < 60) return `${minutes} 分钟前`;
    if (minutes < 1440) return `${Math.floor(minutes / 60)} 小时前`;
    return `${Math.floor(minutes / 1440)} 天前`;
  }

  function pad(value) { return String(value).padStart(2, "0"); }
  function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, char => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#039;" })[char]);
  }

  boot();
})();
