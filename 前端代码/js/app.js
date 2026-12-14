/* 知析 CampusText AI —— 前端交互脚本 */
const $ = (s) => document.querySelector(s);
const $$ = (s) => Array.from(document.querySelectorAll(s));

async function api(path, opt) {
  const res = await fetch(path, opt);
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch (e) {
    // 非 JSON 响应（如网关错误页），保持原始状态码
  }
  if (!res.ok || !json || json.code !== 0) {
    const msg = (json && json.msg) ? json.msg : ("请求失败（HTTP " + res.status + "）");
    throw new Error(msg);
  }
  return json;
}

async function postJson(path, body) {
  return api(path, {
    method: "POST",
    headers: { "Content-Type": "application/json;charset=utf-8" },
    body: JSON.stringify(body || {}),
  });
}

function esc(s) {
  return String(s == null ? "" : s)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function setMsg(el, text, color) {
  el.textContent = text || "";
  el.style.color = color || "#64748b";
}

/** 给按钮加“请求中禁用”，避免连续点击发出并发请求（本地模型只有一个并发位） */
function disableWhile(id, handler) {
  $("#" + id).addEventListener("click", async (ev) => {
    const btn = ev.currentTarget;
    if (btn.disabled) return;
    btn.disabled = true;
    try {
      await handler();
    } finally {
      btn.disabled = false;
    }
  });
}

/* ---------------- 导航切换（支持 #hash 直达） ---------------- */
function showPage(p) {
  $$("#nav a").forEach((x) => x.classList.toggle("active", x.dataset.page === p));
  $$(".page").forEach((s) => s.classList.remove("on"));
  const target = document.getElementById("page-" + p);
  if (target) target.classList.add("on");
  if (p === "overview") loadOverview();
  if (p === "corpus") loadCorpus(0);
  if (p === "history") loadHistory();
}

$$("#nav a").forEach((a) => {
  a.addEventListener("click", () => {
    showPage(a.dataset.page);
    if (location.hash.slice(1) !== a.dataset.page) {
      location.hash = a.dataset.page;
    }
  });
});

window.addEventListener("hashchange", () => showPage(location.hash.slice(1) || "overview"));

/* ---------------- 总览 ---------------- */
async function loadOverview() {
  try {
    const h = await api("/api/检索/健康");
    const idx = h.data.luceneDocs ?? 0;
    $("#stDocs").textContent = h.data.dbDocuments ?? "--";
    $("#stIndex").textContent = h.data.luceneDocs ?? "--";
    // 数据库有数据但索引为 0：多半是索引目录被清掉或服务刚重启还没装载
    const idxEl = $("#stIndex");
    const idxSub = idxEl.parentElement.querySelector(".sub");
    if ((h.data.dbDocuments ?? 0) > 0 && idx === 0) {
      idxEl.style.color = "#f59e0b";
      idxSub.textContent = "索引为空，去语料库页点「重建索引」";
    } else {
      idxEl.style.color = "";
      idxSub.textContent = "Lucene BM25 索引条目";
    }
    const ok = h.data.db === "UP" && h.data.lucene === "UP" && idx > 0;
    $("#stStatus").textContent = ok ? "运行正常" : "部分异常";
    $("#stStatus").style.color = ok ? "#10b981" : "#f59e0b";
  } catch (e) {
    $("#stStatus").textContent = "连接失败";
    $("#stStatus").style.color = "#ef4444";
  }
}

/* ---------------- 语料库 ---------------- */
let curPage = 0;
const PAGE_SIZE = 10;

async function loadCorpus(p) {
  curPage = Math.max(0, p);
  const tb = $("#tbCorpus");
  tb.innerHTML = '<tr><td colspan="6" class="mini" style="padding:24px;text-align:center;">加载中…</td></tr>';
  try {
    const r = await api(`/api/语料/列表?page=${curPage}&size=${PAGE_SIZE}`);
    const items = r.data.items || [];
    if (!items.length) {
      tb.innerHTML = '<tr><td colspan="6" class="mini" style="padding:24px;text-align:center;">暂无数据，请先导入</td></tr>';
    } else {
      tb.innerHTML = items.map((d) => {
        const 全部词 = (d.segContent || "").trim().split(/\s+/).filter(Boolean);
        const 预览 = 全部词.slice(0, 9).join(" · ");
        const 去重数 = new Set(全部词).size;
        return `<tr class="row-click" data-id="${esc(d.id)}" title="点击查看全文">
          <td>${esc(d.id)}</td>
          <td><div class="doc-title" title="${esc(d.title)}">${esc(d.title)}</div><div class="doc-sub">${esc((d.content || "").slice(0, 60))}</div></td>
          <td><span class="t-cat">${esc(d.category)}</span></td>
          <td class="mini">${esc(d.source)}</td>
          <td>
            <div class="doc-seg" title="${esc(d.segContent || "")}">${esc(预览)}</div>
            <div class="doc-seg-num">共 ${全部词.length} 词 · 去重 ${去重数}</div>
          </td>
          <td class="op-cell mini">
            <span class="op-link" data-act="view">看全文</span>
            <span class="op-link" data-act="edit" style="color:#4f46e5;">编辑</span>
            <span class="op-link" data-act="del" style="color:#dc2626;">删除</span>
          </td>
        </tr>`;
      }).join("");
    }
    const total = r.data.total;
    const maxPage = Math.max(1, Math.ceil(total / PAGE_SIZE));
    $("#pgInfo").textContent = `共 ${total} 条 · 第 ${curPage + 1} / ${maxPage} 页`;
    $("#btnPrev").disabled = curPage === 0;
    $("#btnNext").disabled = curPage >= maxPage - 1;
  } catch (e) {
    tb.innerHTML = `<tr><td colspan="6" class="mini" style="padding:24px;text-align:center;color:#ef4444;">加载失败：${esc(e.message)}</td></tr>`;
  }
}

$("#btnRefresh").addEventListener("click", () => loadCorpus(0));

/* 重建索引：数据库与 Lucene 条数对不上时用它修复 */
disableWhile("btnRebuildIndex", async () => {
  const msg = $("#ipMsg");
  if (!confirm("将以数据库为准重灌检索索引，501 条约需 1 秒。确定继续？")) {
    return;
  }
  setMsg(msg, "索引重建中…", "#f59e0b");
  try {
    const r = await postJson("/api/检索/重建", {});
    const d = r.data;
    setMsg(msg, `索引已重建：库 ${d.dbDocuments} 条 / 索引 ${d.luceneDocs} 条，耗时 ${(d.costMs / 1000).toFixed(1)} 秒`,
      d.dbDocuments === d.luceneDocs ? "#10b981" : "#ef4444");
  } catch (e) {
    setMsg(msg, "重建失败：" + e.message, "#ef4444");
  }
});
$("#btnPrev").addEventListener("click", () => loadCorpus(curPage - 1));
$("#btnNext").addEventListener("click", () => loadCorpus(curPage + 1));

/* ---------- 文章详情弹层：语料库 / 智能检索 / 智能问答 共用，可查看、编辑、删除 ---------- */
const docModal = $("#docModal");
let curDoc = null;
let docEditing = false;

function closeDocModal() {
  docModal.style.display = "none";
  setDocEditMode(false);
  setMsg($("#docMsg"), "", "");
}

$("#docClose").addEventListener("click", closeDocModal);
docModal.addEventListener("click", (e) => {
  if (e.target === docModal) closeDocModal();
});
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && docModal.style.display !== "none") closeDocModal();
});

/* 切换「查看 / 编辑」两种状态 */
function setDocEditMode(on) {
  docEditing = on;
  $("#docView").style.display = on ? "none" : "";
  $("#docEdit").style.display = on ? "" : "none";
  $("#docEditStart").style.display = on ? "none" : "";
  $("#docSave").style.display = on ? "" : "none";
  $("#docCancel").style.display = on ? "" : "none";
}

/* 按 id 打开全文，任何页面都能调用 */
async function openDocById(id) {
  const r = await api(`/api/语料/详情?id=${id}`);
  const d = r.data;
  curDoc = d;
  $("#docTitle").textContent = d.title || "（无标题）";
  $("#docMeta").innerHTML =
    `<span class="t-cat">${esc(d.category || "未分类")}</span>` +
    `<span>来源：${esc(d.source || "—")}</span>` +
    `<span>ID：${esc(d.id)}</span>` +
    `<span>创建：${esc((d.createdAt || "—").toString().replace("T", " ").slice(0, 16))}</span>` +
    `<span>正文 ${(d.content || "").length} 字</span>`;
  $("#docContent").textContent = d.content || "（无正文）";
  $("#docSeg").textContent = d.segContent || "（无分词结果）";
  // 编辑框先填好当前值，切到编辑时不用再等
  $("#edTitle").value = d.title || "";
  $("#edCategory").value = d.category || "";
  $("#edSource").value = d.source || "";
  $("#edContent").value = d.content || "";
  setDocEditMode(false);
  setMsg($("#docMsg"), "", "");
  docModal.style.display = "flex";
}

/* 语料库列表：点行进详情，点操作列走编辑 / 删除 */
$("#tbCorpus").addEventListener("click", async (e) => {
  const tr = e.target.closest("tr[data-id]");
  if (!tr) return;
  const act = e.target.closest("[data-act]")?.dataset.act || "view";
  try {
    await openDocById(tr.dataset.id);
    if (act === "edit") setDocEditMode(true);
    if (act === "del") $("#docDelete").click();
  } catch (err) {
    setMsg($("#ipMsg"), "打开详情失败：" + err.message, "#ef4444");
  }
});

$("#docEditStart").addEventListener("click", () => {
  if (!curDoc) return;
  setDocEditMode(true);
  setMsg($("#docMsg"), "改完点「保存修改」，保存后这条会重新分词并刷新索引", "#f59e0b");
});

$("#docCancel").addEventListener("click", () => {
  if (!curDoc) return;
  $("#edTitle").value = curDoc.title || "";
  $("#edCategory").value = curDoc.category || "";
  $("#edSource").value = curDoc.source || "";
  $("#edContent").value = curDoc.content || "";
  setDocEditMode(false);
  setMsg($("#docMsg"), "", "");
});

$("#docSave").addEventListener("click", async () => {
  if (!curDoc) return;
  const title = $("#edTitle").value.trim();
  const content = $("#edContent").value.trim();
  const msg = $("#docMsg");
  if (!title) { setMsg(msg, "标题不能为空", "#ef4444"); return; }
  if (!content) { setMsg(msg, "正文不能为空", "#ef4444"); return; }
  $("#docSave").disabled = true;
  setMsg(msg, "保存中：重新分词 + 更新索引…", "#f59e0b");
  try {
    const r = await postJson("/api/语料/更新", {
      id: curDoc.id,
      title,
      content,
      category: $("#edCategory").value.trim(),
      source: $("#edSource").value.trim(),
    });
    await openDocById(r.data.id);
    setMsg($("#docMsg"), "已保存", "#10b981");
    loadCorpus(curPage);
  } catch (e) {
    setMsg(msg, "保存失败：" + e.message, "#ef4444");
  } finally {
    $("#docSave").disabled = false;
  }
});

$("#docDelete").addEventListener("click", async () => {
  const doc = curDoc;
  if (!doc) return;
  const msg = $("#docMsg");
  if (!confirm(`确定删除《${doc.title}》？删除后检索里也不会再出现。`)) return;
  $("#docDelete").disabled = true;
  setMsg(msg, "删除中…", "#f59e0b");
  try {
    await postJson("/api/语料/删除", { id: doc.id });
    closeDocModal();
    setMsg($("#ipMsg"), "已删除：数据库标记删除，索引同步移除", "#10b981");
    loadCorpus(curPage);
  } catch (e) {
    setMsg(msg, "删除失败：" + e.message, "#ef4444");
  } finally {
    $("#docDelete").disabled = false;
  }
});

/* ---------- 导入前智能识别：自动预填分类 / 来源 / 标题 ---------- */
let ipTitleTouched = false;
let ipCategoryTouched = false;
let ipSourceTouched = false;
let lastSuggestedText = "";
let lastSuggestedTitle = "";
let suggesting = false;

async function runSuggest() {
  const text = $("#ipContent").value.trim();
  const msg = $("#ipMsg");
  if (!text || suggesting) return;
  if (text.length < 10) {
    setMsg(msg, "正文太短，至少 10 个字才能识别", "#f59e0b");
    return;
  }
  if (text === lastSuggestedText) return;
  suggesting = true;
  setMsg(msg, "识别中：分类 + 来源 + 拟标题…", "#f59e0b");
  try {
    const r = await postJson("/api/语料/智能建议", { content: text });
    const d = r.data;
    const curTitle = $("#ipTitle").value.trim();
    // 标题：用户没动过、还是空的、或者还是上次的自动标题，才覆盖
    const titleApplied = !ipTitleTouched || curTitle === "" || curTitle === lastSuggestedTitle;
    if (titleApplied) {
      $("#ipTitle").value = d.title || "";
    }
    lastSuggestedTitle = d.title || "";
    if (!ipCategoryTouched) {
      const sel = $("#ipCategory");
      const hit = Array.from(sel.options).find((o) => o.value === d.category);
      if (hit) sel.value = d.category;
    }
    if (!ipSourceTouched) {
      const sel = $("#ipSource");
      const hit = Array.from(sel.options).find((o) => o.value === d.source);
      if (hit) sel.value = d.source;
    }
    lastSuggestedText = text;
    const conf = d.categoryConfidence != null ? Math.round(d.categoryConfidence * 100) + "%" : "";
    const confText = d.categoryConfidence == null ? ""
      : (d.categoryConfidence >= 0.5 ? `（${conf}）` : `（置信度 ${conf}，偏低，建议核对）`);
    setMsg(msg,
      `已预填：分类「${d.category}」${confText} · 来源「${d.source}」 · ` +
      (titleApplied ? `标题由${d.titleMethod}给出` : `标题保留你手动填写的内容`) +
      `，均可自行修改`,
      "#10b981");
  } catch (e) {
    setMsg(msg, "识别失败：" + e.message, "#ef4444");
  } finally {
    suggesting = false;
  }
}

$("#btnSuggest").addEventListener("click", runSuggest);
$("#ipContent").addEventListener("blur", () => {
  if ($("#ipContent").value.trim().length >= 10) runSuggest();
});
$("#ipTitle").addEventListener("input", () => { ipTitleTouched = true; });
$("#ipCategory").addEventListener("change", () => { ipCategoryTouched = true; });
$("#ipSource").addEventListener("change", () => { ipSourceTouched = true; });

$("#btnImport").addEventListener("click", async () => {
  const title = $("#ipTitle").value.trim();
  const content = $("#ipContent").value.trim();
  const msg = $("#ipMsg");
  if (!title || !content) {
    setMsg(msg, "标题和正文不能为空", "#ef4444");
    return;
  }
  setMsg(msg, "导入中…");
  const btn = $("#btnImport");
  btn.disabled = true;
  try {
    const r = await postJson("/api/语料/导入", {
      title,
      content,
      category: $("#ipCategory").value,
      source: $("#ipSource").value,
    });
    setMsg(msg, `导入成功（ID ${r.data.id}，耗时 ${r.costMs} ms）`, "#10b981");
    $("#ipTitle").value = "";
    $("#ipContent").value = "";
    ipTitleTouched = false;
    ipCategoryTouched = false;
    ipSourceTouched = false;
    lastSuggestedText = "";
    lastSuggestedTitle = "";
    loadCorpus(0);
  } catch (e) {
    const dup = e.message.indexOf("已在语料库中") >= 0;
    setMsg(msg, dup ? e.message : "导入失败：" + e.message, dup ? "#f59e0b" : "#ef4444");
  } finally {
    btn.disabled = false;
  }
});

/* ---------------- 分词工作台 ---------------- */
disableWhile("btnSeg", async () => {
  const text = $("#segText").value.trim();
  const msg = $("#segMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "计算中…");
  try {
    const r = await postJson("/api/语料/分词", { text });
    const d = r.data;

    $("#jiebaMeta").textContent = `共 ${d.jiebaCount} 个词 · 耗时 ${d.jiebaMs} ms`;
    $("#jiebaChips").innerHTML = d.jieba
      .map((w) => `<span class="chip">${esc(w)}</span>`).join("");

    $("#hanlpMeta").textContent = `共 ${d.hanlpCount} 个词 · 耗时 ${d.hanlpMs} ms`;
    $("#hanlpChips").innerHTML = (d.hanlp || [])
      .map((t) => `<span class="chip alt">${esc(t.word)}<span class="pos">${esc(t.nature)}</span></span>`)
      .join("");
    setMsg(msg, `完成：jieba ${d.jiebaCount} 词 / HanLP ${d.hanlpCount} 词`, "#10b981");
  } catch (e) {
    setMsg(msg, "分词失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 关键词提取 ---------------- */
$("#btnKw").addEventListener("click", async () => {
  const text = $("#kwText").value.trim();
  const msg = $("#kwMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "计算中…");
  try {
    const r = await postJson("/api/关键词/提取", { text, topN: Number($("#kwTopN").value) });
    const d = r.data;

    $("#kwTfidfMeta").textContent = `词总数 ${d.wordTotal} · 耗时 ${d.tfidfMs} ms`;
    $("#kwTfidf").innerHTML = d.tfidf
      .map((k) => `<span class="chip">${esc(k.word)}<span class="pos">${esc(k.score)}</span></span>`).join("");

    $("#kwTrMeta").textContent = `耗时 ${d.textrankMs} ms`;
    $("#kwTr").innerHTML = d.textrank
      .map((k) => `<span class="chip alt">${esc(k.word)}<span class="pos">${esc(k.score)}</span></span>`).join("");

    $("#kwMerge").innerHTML = d.merged
      .map((k) => `<span class="chip">${esc(k.word)}<span class="pos">${esc(k.score)} · ${esc(k.source)}</span></span>`).join("");

    setMsg(msg, `完成，总耗时 ${d.costMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "提取失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 实体识别 ---------------- */
function buildHighlight(text, entities) {
  let out = "";
  let pos = 0;
  entities.forEach((e) => {
    const s = Math.max(e.start, pos);
    const en = Math.max(e.end, s);
    if (s > pos) out += esc(text.slice(pos, s));
    if (en > s) {
      out += `<span class="hl hl-${esc(e.type)}">${esc(text.slice(s, en))}</span>`;
    }
    pos = en;
  });
  out += esc(text.slice(pos));
  return out;
}

$("#btnNer").addEventListener("click", async () => {
  const text = $("#nerText").value.trim();
  const msg = $("#nerMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "识别中…");
  try {
    const r = await postJson("/api/实体/识别", { text });
    const d = r.data;

    $("#nerHighlight").innerHTML = buildHighlight(text, d.entities || []);

    const rows = (d.entities || []).map((e, i) => `<tr>
      <td>${i + 1}</td>
      <td><b>${esc(e.text)}</b></td>
      <td><span class="t-cat">${esc(e.type)}</span></td>
      <td class="mini">${e.start}-${e.end}</td>
      <td class="mini">${esc(e.engine)}</td>
    </tr>`).join("");
    $("#nerTable").innerHTML = rows || '<tr><td colspan="5" class="mini" style="padding:16px;text-align:center;">未识别到实体</td></tr>';

    $("#nerStat").innerHTML = Object.keys(d.summary || {})
      .map((k) => `<span class="chip">${esc(k)} ${d.summary[k]}</span>`).join("");

    setMsg(msg, `共 ${d.total} 个实体，耗时 ${d.costMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "识别失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 文本分类 ---------------- */
async function predictClass() {
  const text = $("#clsText").value.trim();
  const msg = $("#clsMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "预测中…");
  try {
    const r = await postJson("/api/分类/预测", { text, topN: 3 });
    const d = r.data;

    $("#clsLabel").textContent = d.label;
    $("#clsConf").textContent = `置信度 ${(Number(d.confidence) * 100).toFixed(1)}% · 命中特征词 ${d.featureHit} 个 · 耗时 ${d.costMs} ms`;
    $("#clsModel").textContent = `模型：语料 ${d.model.docTotal} 条 · 词表 ${d.model.vocabSize} 词 · 类别 ${d.model.categories} 个`;

    $("#clsBars").innerHTML = d.top.map((t) => {
      const w = Math.max(2, Number(t.prob) * 100);
      const ev = (t.evidence || []).slice(0, 3).map((x) => x.word).join(" / ");
      return `<div class="bar-row">
        <div class="top"><span>${esc(t.category)}</span><span class="mini">${(Number(t.prob) * 100).toFixed(1)}%</span></div>
        <div class="bar"><i style="width:${w}%"></i></div>
        <div class="mini" style="margin-top:4px;">证据词：${esc(ev || "无")}</div>
      </div>`;
    }).join("");

    setMsg(msg, "预测完成", "#10b981");
  } catch (e) {
    setMsg(msg, "预测失败：" + e.message, "#ef4444");
  }
}

$("#btnCls").addEventListener("click", predictClass);

disableWhile("btnTrain", async () => {
  const msg = $("#clsMsg");
  setMsg(msg, "训练中…");
  try {
    const r = await postJson("/api/分类/训练", {});
    const d = r.data;
    setMsg(msg, `训练完成：${d.docTotal} 条语料 / ${d.vocabSize} 词 / ${d.categories} 类，耗时 ${d.trainMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "训练失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 情感分析 ---------------- */
$("#btnSent").addEventListener("click", async () => {
  const text = $("#sentText").value.trim();
  const msg = $("#sentMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "分析中…");
  try {
    const r = await postJson("/api/情感/分析", { text });
    const d = r.data;

    const cls = d.polarity === "正向" ? "pos" : d.polarity === "负向" ? "neg" : "neu";
    $("#sentBadge").className = "badge " + cls;
    $("#sentBadge").textContent = d.polarity;
    $("#sentScore").textContent = `总分 ${d.score}`;
    $("#sentCount").textContent = `命中情感词 ${d.hitCount} 个（正向 ${d.positiveCount} / 负向 ${d.negativeCount}）`;

    $("#sentHits").innerHTML = (d.hits || [])
      .map((h) => `<span class="chip">${esc(h.word)}<span class="pos">${esc(h.contribution)}${h.negated ? " · 否定" : ""}${h.degree > 1 ? " · ×" + h.degree : ""}</span></span>`)
      .join("") || '<span class="mini">未命中情感词</span>';

    $("#sentList").innerHTML = (d.sentences || []).map((s) => {
      const c = s.polarity === "正向" ? "pos" : s.polarity === "负向" ? "neg" : "neu";
      return `<div class="hit">
        <span class="badge ${c}">${esc(s.polarity)} ${esc(s.score)}</span>
        <div class="s" style="margin-top:8px;">${esc(s.sentence)}</div>
      </div>`;
    }).join("") || '<p class="mini">没有可拆分的句子</p>';

    setMsg(msg, `完成，耗时 ${d.costMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "分析失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 文本聚类 ---------------- */
disableWhile("btnCluster", async () => {
  const msg = $("#clusMsg");
  setMsg(msg, "聚类中…");
  try {
    const r = await postJson("/api/聚类/运行", { k: Number($("#clusK").value), topN: 8 });
    const d = r.data;

    $("#clusBox").innerHTML = d.clusters.map((c) => {
      const cats = Object.keys(c.categories || {}).slice(0, 2)
        .map((k) => `${k} ${c.categories[k]}条`).join("，");
      const docs = c.members || [];
      const rows = docs.map((m) => `
        <div class="cluster-doc" data-doc-id="${esc(m.docId)}" title="点击查看全文">
          <span class="cd-id">${esc(m.docId)}</span>
          <span class="cd-t">${esc(m.title)}</span>
          <span class="cd-c">${esc(m.category || "")}</span>
        </div>`).join("");
      return `<div class="card cluster-card">
        <h4>簇 ${c.clusterId} · ${c.size} 条文档</h4>
        <div class="chips">${(c.topWords || []).map((w) => `<span class="chip">${esc(w.word)}</span>`).join("")}</div>
        <p class="mini mt">主要标签：${esc(cats || "无")}</p>
        <p class="mini" style="margin-top:6px;">簇内文档（点一条看全文）</p>
        <div class="cluster-docs">${rows || '<p class="mini">（空簇）</p>'}</div>
      </div>`;
    }).join("");

    setMsg(msg, `完成：${d.docTotal} 条文档 / 词表 ${d.vocabSize} / 迭代 ${d.iterations} 次 / 耗时 ${d.costMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "聚类失败：" + e.message, "#ef4444");
  }
});

/* 聚类结果里点任意一条文档，直接打开全文 */
$("#clusBox").addEventListener("click", async (e) => {
  const el = e.target.closest("[data-doc-id]");
  if (!el) return;
  try {
    await openDocById(el.dataset.docId);
  } catch (err) {
    setMsg($("#clusMsg"), "打开失败：" + err.message, "#ef4444");
  }
});

/* ---------------- 检索 ---------------- */
$("#btnSearch").addEventListener("click", async () => {
  const q = $("#qText").value.trim();
  const topK = $("#qTopK").value;
  const msg = $("#qMsg");
  const box = $("#qResult");
  if (!q) {
    setMsg(msg, "请输入检索词", "#ef4444");
    return;
  }
  setMsg(msg, "检索中…");
  try {
    const r = await api(`/api/检索/搜索?q=${encodeURIComponent(q)}&topK=${topK}`);
    const hits = r.data.hits || [];
    const 命中总数 = r.data.totalHit != null ? r.data.totalHit : r.data.hitCount;
    setMsg(msg, `共命中 ${命中总数} 条，本次显示前 ${r.data.hitCount} 条 · 耗时 ${r.costMs} ms`);
    if (!hits.length) {
      box.innerHTML = '<div class="empty"><div class="big">∅</div>没有命中结果，换个关键词试试</div>';
      return;
    }
    box.innerHTML = hits.map((h) => `
      <div class="hit row-click" data-doc-id="${esc(h.docId)}" title="点击查看全文">
        <div class="t">${esc(h.title)}</div>
        <div class="s">${esc(h.snippet)}</div>
        <div class="meta">
          <span class="score">${esc(h.score)}</span>
          <span class="t-cat">${esc(h.category)}</span>
          <span class="mini">${esc(h.source)} · docId ${esc(h.docId)} · 点击看全文</span>
        </div>
      </div>`).join("");
  } catch (e) {
    setMsg(msg, "检索失败：" + e.message, "#ef4444");
    box.innerHTML = "";
  }
});

/* 检索命中项：点一下弹出全文（与语料库详情同一弹层） */
$("#qResult").addEventListener("click", async (e) => {
  const hit = e.target.closest("[data-doc-id]");
  if (!hit) return;
  try {
    await openDocById(hit.dataset.docId);
  } catch (err) {
    setMsg($("#qMsg"), "打开全文失败：" + err.message, "#ef4444");
  }
});

/* ---------------- 文本摘要 ---------------- */
$("#btnSumExtract").addEventListener("click", async () => {
  const text = $("#sumText").value.trim();
  const msg = $("#sumMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "抽取中…");
  try {
    const r = await postJson("/api/摘要/提取", { text, topN: Number($("#sumTopN").value) });
    const d = r.data;
    $("#sumExtract").textContent = d.summary;
    $("#sumExtractMeta").textContent = `原 ${d.text.length} 字 → 摘要 ${d.summary.length} 字 · 压缩率 ${(d.compressRate * 100).toFixed(1)}% · 耗时 ${d.costMs} ms`;
    setMsg(msg, "抽取完成", "#10b981");
  } catch (e) {
    setMsg(msg, "抽取失败：" + e.message, "#ef4444");
  }
});

disableWhile("btnSumGen", async () => {
  const text = $("#sumText").value.trim();
  const msg = $("#sumMsg");
  if (!text) {
    setMsg(msg, "请输入文本", "#ef4444");
    return;
  }
  setMsg(msg, "本地模型生成中，约需 2-4 秒…", "#f59e0b");
  try {
    const r = await postJson("/api/摘要/生成", { text, topN: 200 });
    const d = r.data;
    $("#sumGen").textContent = d.summary;
    $("#sumGenMeta").textContent = `原 ${d.originLength} 字 → 摘要 ${d.summaryLength} 字 · 耗时 ${(d.costMs / 1000).toFixed(1)} 秒`;
    setMsg(msg, "生成完成", "#10b981");
  } catch (e) {
    setMsg(msg, "生成失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 智能问答 ---------------- */
disableWhile("btnQa", async () => {
  const question = $("#qaText").value.trim();
  const msg = $("#qaMsg");
  if (!question) {
    setMsg(msg, "请输入问题", "#ef4444");
    return;
  }
  setMsg(msg, "检索并生成中，约需 1-3 秒…", "#f59e0b");
  try {
    const r = await postJson("/api/问答/提问", { text: question, topN: Number($("#qaTopK").value) });
    const d = r.data;
    $("#qaAnswer").textContent = d.answer;
    $("#qaSources").innerHTML = (d.sources || []).map((s) => `
      <div class="hit row-click" data-doc-id="${esc(s.docId)}" title="点击查看引用原文">
        <div class="t">${esc(s.title)}</div>
        <div class="meta"><span class="score">BM25 ${esc(s.score)}</span><span class="mini">docId ${esc(s.docId)} · 点击看原文</span></div>
      </div>`).join("") || '<p class="mini">无引用来源</p>';
    setMsg(msg, `检索 ${d.retrieved} 条 · 检索 ${d.retrieveMs} ms · 生成 ${d.generateMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "问答失败：" + e.message, "#ef4444");
  }
});

/* 问答引用来源：点一下打开原始文章 */
$("#qaSources").addEventListener("click", async (e) => {
  const hit = e.target.closest("[data-doc-id]");
  if (!hit) return;
  try {
    await openDocById(hit.dataset.docId);
  } catch (err) {
    setMsg($("#qaMsg"), "打开原文失败：" + err.message, "#ef4444");
  }
});

/* ---------------- 报告生成 ---------------- */
disableWhile("btnReport", async () => {
  const msg = $("#repMsg");
  const topic = $("#repTopic").value.trim();
  if (!topic) {
    setMsg(msg, "请先填写报告主题", "#ef4444");
    $("#repTopic").focus();
    return;
  }
  setMsg(msg, "统计 + 情感抽样 + 模型撰写中，约需 4-8 秒…", "#f59e0b");
  try {
    const r = await postJson("/api/报告/生成", { text: topic });
    const d = r.data;
    $("#repStat").textContent = d.statistics;
    $("#repBody").textContent = d.report;
    setMsg(msg, `完成：语料 ${d.docTotal} 条 · 情感抽样 ${d.sentimentSample} 条 · 生成 ${(d.generateMs / 1000).toFixed(1)} 秒`, "#10b981");
  } catch (e) {
    setMsg(msg, "生成失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 内容创作：整篇生成 + 逐段改 ---------------- */
let ctCategory = "未分类";
let ctType = "通知";

function ctWordCount(s) {
  return (s || "").replace(/\s/g, "").length;
}

function renderCtParas(list) {
  const box = $("#ntParas");
  if (!list || !list.length) {
    box.innerHTML = '<p class="mini">没有生成正文，请调整要求后重试</p>';
    refreshCtFoot();
    return;
  }
  box.innerHTML = list.map((p, i) => `
    <div class="nt-para" data-i="${i}">
      <div class="nt-para-head">
        <b class="nt-idx nt-no">${i + 1}</b>
        <span><b class="nt-wc">${ctWordCount(p)}</b> 字</span>
        <span class="nt-para-meta nt-para-tip">可直接改字</span>
      </div>
      <textarea class="nt-text">${esc(p)}</textarea>
      <div class="nt-para-ops">
        <input class="nt-ins" placeholder="这一段的修改要求，例如：末尾加上12月20日截止，逾期不受理">
        <button class="nt-mini-btn nt-rewrite">改写</button>
        <button class="nt-mini-btn expand nt-expand">扩写</button>
        <button class="nt-mini-btn danger nt-del">删除</button>
      </div>
    </div>`).join("");
  refreshCtFoot();
}

function renumberCtParas() {
  $$("#ntParas .nt-para").forEach((card, i) => {
    card.dataset.i = i;
    const no = card.querySelector(".nt-no");
    if (no) no.textContent = i + 1;
  });
}

function refreshCtFoot() {
  const cards = $$("#ntParas .nt-para");
  const words = cards.reduce((n, card) => {
    const ta = card.querySelector("textarea.nt-text");
    return n + ctWordCount(ta ? ta.value : "");
  }, 0);
  $("#ntFoot").textContent = `共 ${cards.length} 段 · ${words} 字`;
}

function collectCt() {
  const title = $("#ntTitle").value.trim();
  const paras = $$("#ntParas textarea.nt-text").map((t) => t.value.trim()).filter(Boolean);
  return { title, paras, body: paras.join("\n\n") };
}

/* 生成整篇 */
disableWhile("btnNoticeGen", async () => {
  const msg = $("#ntMsg");
  const prompt = $("#ntPrompt").value.trim();
  if (!prompt) {
    setMsg(msg, "请先写一句创作要求", "#ef4444");
    $("#ntPrompt").focus();
    return;
  }
  if (prompt.length < 4) {
    setMsg(msg, "要求太短，说清楚要写什么内容", "#ef4444");
    $("#ntPrompt").focus();
    return;
  }
  setMsg(msg, "本地模型写开头，大约 3 秒…", "#f59e0b");
  try {
    const r = await postJson("/api/创作/生成", {
      prompt,
      type: $("#ntType").value,
      tone: $("#ntTone").value,
      words: 100,
    });
    const d = r.data;
    ctCategory = d.category || "未分类";
    ctType = d.type || "通知";
    $("#ntTitle").value = d.title || "";
    renderCtParas(d.paragraphs || []);
    $("#ntEditorCard").style.display = "";
    $("#ntMeta").textContent =
      `文种：${d.type} · 分类建议：${d.category === "未分类" ? "未识别（存入时可自选）" : d.category}`;
    setCtStep(2);
    setMsg(msg, `已生成标题和 ${d.wordCount} 字的开头；点「扩写」可以把它写长，点「添加一段」继续往下写`, "#10b981");
    $("#ntEditorCard").scrollIntoView({ behavior: "smooth", block: "start" });
  } catch (e) {
    setMsg(msg, "生成失败：" + e.message, "#ef4444");
  }
});

/* 步骤条高亮：1 写要求 / 2 逐段扩写 / 3 送去分析 */
function setCtStep(n) {
  $$(".ct-step").forEach((el, i) => el.classList.toggle("on", i === n - 1));
}

/* 段落操作：改写 / 删除 / 实时字数 */
$("#ntParas").addEventListener("input", (e) => {
  if (e.target.classList.contains("nt-text")) {
    const card = e.target.closest(".nt-para");
    const wc = card && card.querySelector(".nt-wc");
    if (wc) wc.textContent = ctWordCount(e.target.value);
    refreshCtFoot();
  }
});

$("#ntParas").addEventListener("click", async (e) => {
  const card = e.target.closest(".nt-para");
  if (!card) return;

  if (e.target.classList.contains("nt-del")) {
    card.remove();
    renumberCtParas();
    refreshCtFoot();
    return;
  }

  const isRewrite = e.target.classList.contains("nt-rewrite");
  const isExpand = e.target.classList.contains("nt-expand");
  if (!isRewrite && !isExpand) return;

  const ta = card.querySelector(".nt-text");
  const ins = card.querySelector(".nt-ins");
  const msg = $("#ntMsg");
  const text = ta.value.trim();
  const instruction = ins.value.trim();
  const no = Number(card.dataset.i) + 1;

  if (isRewrite) {
    if (!text) {
      setMsg(msg, "这一段是空的", "#f59e0b");
      return;
    }
    if (!instruction) {
      setMsg(msg, "请先写这一段的修改要求", "#f59e0b");
      ins.focus();
      return;
    }
  } else if (!text && !instruction) {
    setMsg(msg, "请先写这一段的扩写要求，或先输入一段文字", "#f59e0b");
    ins.focus();
    return;
  }

  const btn = e.target;
  btn.disabled = true;
  card.classList.add("busy");
  setMsg(msg, isExpand
    ? (text ? `正在扩写第 ${no} 段，大约 3 秒…` : `正在生成第 ${no} 段，大约 3 秒…`)
    : `正在改写第 ${no} 段，大约 2 秒…`, "#f59e0b");
  try {
    const r = await postJson(isExpand ? "/api/创作/扩写" : "/api/创作/改写", {
      text,
      instruction,
      type: ctType,
      title: $("#ntTitle").value.trim(),
      context: collectCt().body,
    });
    ta.value = r.data.text;
    ins.value = "";
    const wc = card.querySelector(".nt-wc");
    if (wc) wc.textContent = r.data.wordCount;
    refreshCtFoot();
    if (isExpand) {
      const from = r.data.originWordCount;
      setMsg(msg, from > 0
        ? `第 ${no} 段已扩写：${from} 字 → ${r.data.wordCount} 字`
        : `第 ${no} 段已生成（${r.data.wordCount} 字）`, "#10b981");
    } else {
      setMsg(msg, `第 ${no} 段已改写（${r.data.wordCount} 字）`, "#10b981");
    }
  } catch (err) {
    setMsg(msg, (isExpand ? "扩写失败：" : "改写失败：") + err.message, "#ef4444");
  } finally {
    btn.disabled = false;
    card.classList.remove("busy");
  }
});

/* 手动加一段 */
$("#btnNoticeAddPara").addEventListener("click", () => {
  const card = document.createElement("div");
  card.className = "nt-para";
  card.innerHTML = `
    <div class="nt-para-head">
      <b class="nt-idx nt-no">-</b>
      <span><b class="nt-wc">0</b> 字</span>
      <span class="nt-para-meta nt-para-tip">新段落</span>
    </div>
    <textarea class="nt-text" placeholder="在这里写内容，或只写一句要求再让模型补写"></textarea>
    <div class="nt-para-ops">
      <input class="nt-ins" placeholder="这一段的要求，例如：补充报名方式与联系人">
      <button class="nt-mini-btn nt-rewrite">改写</button>
      <button class="nt-mini-btn expand nt-expand">扩写</button>
      <button class="nt-mini-btn danger nt-del">删除</button>
    </div>`;
  $("#ntParas").appendChild(card);
  renumberCtParas();
  refreshCtFoot();
  card.querySelector("textarea").focus();
});

/* 复制全文 */
$("#btnNoticeCopy").addEventListener("click", async () => {
  const msg = $("#ntMsg");
  const { title, body } = collectCt();
  if (!title && !body) {
    setMsg(msg, "还没有内容可复制", "#f59e0b");
    return;
  }
  const full = (title ? title + "\n\n" : "") + body;
  try {
    await navigator.clipboard.writeText(full);
    setMsg(msg, `已复制全文（${ctWordCount(full)} 字）`, "#10b981");
  } catch (e) {
    setMsg(msg, "复制失败，请手动选中文本复制", "#ef4444");
  }
});

/* 存入语料库 */
disableWhile("btnNoticeSave", async () => {
  const msg = $("#ntMsg");
  const { title, body } = collectCt();
  if (!title) {
    setMsg(msg, "标题不能为空", "#ef4444");
    $("#ntTitle").focus();
    return;
  }
  if (!body) {
    setMsg(msg, "正文不能为空", "#ef4444");
    return;
  }
  // 按文种归到语料库已有的四类来源，避免统计里出现第五类
  const srcMap = {
    "新闻稿": "校园新闻",
    "公众号推文": "评论文本",
    "活动文案": "评论文本",
    "朋友圈文案": "评论文本",
  };
  const source = srcMap[ctType] || "通知公告";
  setMsg(msg, "正在存入语料库…", "#f59e0b");
  try {
    const r = await postJson("/api/语料/导入", {
      title,
      content: body,
      category: ctCategory,
      source,
    });
    setMsg(msg, `已存入语料库（ID ${r.data.id} · 分类「${ctCategory}」· 来源「${source}」），可在语料库管理中查看`, "#10b981");
  } catch (e) {
    const dup = e.message.indexOf("已在语料库中") >= 0;
    setMsg(msg, dup ? e.message : "存入失败：" + e.message, dup ? "#f59e0b" : "#ef4444");
  }
});

/* 送去分析：把成稿填进对应分析页并自动跑一次，保证创作与分析链路打通 */
const CT_SEND = {
  segment: { page: "segment", box: "#segText", btn: "#btnSeg" },
  keyword: { page: "keyword", box: "#kwText", btn: "#btnKw" },
  ner: { page: "ner", box: "#nerText", btn: "#btnNer" },
  classify: { page: "classify", box: "#clsText", btn: "#btnCls" },
  sentiment: { page: "sentiment", box: "#sentText", btn: "#btnSent" },
  summary: { page: "summary", box: "#sumText", btn: "#btnSumExtract" },
  search: { page: "search", box: "#qText", btn: "#btnSearch" },
};

$$(".ct-tool").forEach((btn) => {
  btn.addEventListener("click", () => {
    const key = btn.dataset.send;
    const conf = CT_SEND[key];
    if (!conf) return;
    const { title, body } = collectCt();
    if (!title && !body) {
      setMsg($("#ntMsg"), "还没有成稿，先生成或写一段再来", "#f59e0b");
      return;
    }
    // 检索页只要一个检索词，用标题更准；其余页面要整篇正文
    const payload = key === "search"
      ? (title || body.slice(0, 20))
      : (title ? title + "\n\n" + body : body);
    const box = $(conf.box);
    if (box) {
      box.value = payload;
    }
    setCtStep(3);
    showPage(conf.page);
    location.hash = conf.page;
    window.scrollTo({ top: 0, behavior: "smooth" });
    // 切页后自动跑一次，用户不用再点按钮
    const runBtn = $(conf.btn);
    if (runBtn) {
      setTimeout(() => runBtn.click(), 260);
    }
  });
});
disableWhile("btnEval", async () => {
  const msg = $("#clsMsg");
  setMsg(msg, "评估中：分层留出 20% + 重新训练…", "#f59e0b");
  try {
    const r = await postJson("/api/分类/评估", { testRatio: 0.2 });
    const d = r.data;
    const m = d.metrics || {};
    $("#evalCard").style.display = "block";
    const items = [
      ["准确率", m.accuracy], ["宏平均精确率", m.macroPrecision],
      ["宏平均召回率", m.macroRecall], ["宏平均 F1", m.macroF1],
    ];
    $("#evalMetrics").innerHTML = items.map(([k, v]) =>
      `<div class="card stat"><div class="label">${k}</div><div class="value" style="font-size:22px;">${(Number(v) * 100).toFixed(2)}%</div></div>`).join("");

    $("#evalTable").innerHTML = (d.perClass || []).map((p) => `<tr>
      <td><b>${esc(p.category)}</b></td>
      <td>${p.support}</td>
      <td>${(Number(p.precision) * 100).toFixed(1)}%</td>
      <td>${(Number(p.recall) * 100).toFixed(1)}%</td>
      <td>${(Number(p.f1) * 100).toFixed(1)}%</td>
    </tr>`).join("") || '<tr><td colspan="5" class="mini">无数据</td></tr>';

    setMsg(msg, `评估完成：训练 ${d.trainSize} 条 / 测试 ${d.testSize} 条 / 正确 ${d.correct} 条，耗时 ${d.costMs} ms`, "#10b981");
  } catch (e) {
    setMsg(msg, "评估失败：" + e.message, "#ef4444");
  }
});

/* ---------------- 分析历史 ---------------- */
function fmtTime(v) {
  if (v == null) return "--";
  if (typeof v === "number") {
    const dt = new Date(v);
    const p = (n) => String(n).padStart(2, "0");
    return `${dt.getFullYear()}-${p(dt.getMonth() + 1)}-${p(dt.getDate())} ${p(dt.getHours())}:${p(dt.getMinutes())}`;
  }
  if (Array.isArray(v)) {
    const [y, m, d, h, mi] = v;
    const p = (n) => String(n || 0).padStart(2, "0");
    return `${y}-${p(m)}-${p(d)} ${p(h)}:${p(mi)}`;
  }
  return String(v).replace("T", " ").slice(0, 16);
}

async function loadHistory() {
  const msg = $("#hisMsg");
  setMsg(msg, "加载中…");
  try {
    const r = await api("/api/历史/总览");
    const d = r.data || {};
    const counts = d.counts || {};

    $("#hisStats").innerHTML = Object.keys(counts).map((k) =>
      `<div class="card stat"><div class="label">${esc(k)}</div><div class="value" style="font-size:24px;">${counts[k]}</div></div>`).join("")
      || '<div class="card stat"><div class="label">暂无统计</div></div>';

    const rc = d.recent || {};
    const empty = (n) => `<tr><td colspan="${n}" class="mini">暂无记录</td></tr>`;

    $("#hisKeyword").innerHTML = (rc.keyword || []).map((x) => `<tr>
      <td>${x.id}</td><td class="mini">${esc(x.algorithm)}</td><td>${x.top_n}</td>
      <td>${x.cost_ms} ms</td><td class="mini">${fmtTime(x.created_at)}</td></tr>`).join("") || empty(5);

    $("#hisClassify").innerHTML = (rc.classify || []).map((x) => `<tr>
      <td>${x.id}</td><td><b>${esc(x.label)}</b></td><td>${(Number(x.score) * 100).toFixed(1)}%</td>
      <td class="mini">${fmtTime(x.created_at)}</td></tr>`).join("") || empty(4);

    $("#hisSentiment").innerHTML = (rc.sentiment || []).map((x) => `<tr>
      <td>${x.id}</td><td>${esc(x.polarity)}</td><td>${x.score}</td>
      <td class="mini">${fmtTime(x.created_at)}</td></tr>`).join("") || empty(4);

    $("#hisRetrieval").innerHTML = (rc.retrieval || []).map((x) => `<tr>
      <td>${x.id}</td><td class="mini">${esc(x.query)}</td><td>${x.hit_count}</td>
      <td>${x.cost_ms} ms</td></tr>`).join("") || empty(4);

    $("#hisQa").innerHTML = (rc.qa || []).map((x) => `<tr>
      <td>${x.id}</td><td class="mini">${esc(x.title)}</td>
      <td class="mini">${fmtTime(x.created_at)}</td></tr>`).join("") || empty(3);

    $("#hisReport").innerHTML = (rc.report || []).map((x) => `<tr>
      <td>${x.id}</td><td>${esc(x.title)}</td>
      <td class="mini">${fmtTime(x.created_at)}</td></tr>`).join("") || empty(3);

    setMsg(msg, "记录已刷新", "#10b981");
  } catch (e) {
    setMsg(msg, "加载失败：" + e.message, "#ef4444");
  }
}

$("#btnHistoryRefresh").addEventListener("click", loadHistory);

/* ---------------- 初始化 ---------------- */
showPage(location.hash.slice(1) || "overview");

/* ---------------- 示例文本：默认留空，点「填入示例」才写入 ---------------- */
const 示例文本 = {
  segText: "重庆财经学院教务处通知：请各学院于12月15日前将推荐名单报送学生工作处，逾期不再受理。",
  kwText: "重庆财经学院教务处发布通知：2026年度国家奖学金评审工作正式启动，各学院须于12月15日前完成初评并将材料报送至行政楼302办公室。评审材料包括成绩单、获奖证明、社会实践记录等，逾期报送的材料将不予受理。评审结果预计于12月底公示。",
  nerText: "重庆财经学院教务处通知：请各学院于12月15日前报送国家奖学金评审材料，咨询电话13812345678，联系人张伟老师，地点在行政楼302办公室，评审金额为每生每年8000元。",
  clsText: "关于开展2026年度国家奖学金评审工作的通知：请各学院于12月15日前报送评审材料，逾期不予受理，评审结果将在校内公示。",
  sentText: "食堂的饭菜太贵了，排队也非常慢，工作人员态度冷漠，实在太失望了。不过图书馆环境很整洁，学习氛围相当好，自习座位也很充足。",
  sumText: "重庆财经学院教务处发布通知：2026年度国家奖学金评审工作正式启动。各学院须于12月15日前完成初评并将材料报送至行政楼302办公室。评审材料包括成绩单、获奖证明、社会实践记录等。逾期报送的材料将不予受理。评审结果预计于12月底公示。如有疑问请咨询教务处张老师，电话13812345678。",
  qText: "奖学金申请材料",
  qaText: "国家奖学金的材料什么时候截止提交？"
};

document.querySelectorAll("[data-demo]").forEach(function (按钮) {
  const 目标 = document.getElementById(按钮.dataset.demo);
  const 原文 = 示例文本[按钮.dataset.demo];
  if (!目标 || !原文) return;
  按钮.addEventListener("click", function () {
    目标.value = 原文;
    目标.focus();
    目标.dispatchEvent(new Event("input", { bubbles: true }));
  });
});
