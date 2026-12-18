package com.miyoshi.editor.doc

/**
 * 「代码示例」模板。
 *
 * 存成 Kotlin 常量而不是 assets 文件：生成时需要能直接写盘，且要随包体一起走，
 * 放这里可用 IDE 检查语法和中文标点，避免 assets 里出现偷偷混进来的全角符号。
 */
object CodeSamples {

    /** GG 常驻菜单模板：函数名即菜单文字，子菜单用「表的第一项写名字」 */
    val GG_UI_MENU = """
--[[============================================================================
  常驻 GG 菜单
  ----------------------------------------------------------------------------
  加功能 = 写一个函数 + 把它放进 ui 表，函数名就是菜单上的文字：

      function 功能1()
          toast("功能1")
      end

      ui = {
          功能1,
          功能2,
      }

  子菜单：表的第一项写名字，后面照旧放函数（可以继续往里嵌套）：

      ui = {
          功能1,
          { "子菜单",
              子功能1,
              子功能2,
              { "更深一层", 深层功能 },
          },
      }

  约定：
    · 功能函数写成全局 function 名字()，不要加 local（菜单文字靠函数名取）
    · 点 GG 悬浮图标弹出菜单，返回键收起菜单，脚本不退出
    · 顶层选「退出脚本」才结束；功能出错只弹提示，不影响常驻
============================================================================]]

TITLE   = "我的菜单"
RUNNING = true

-- 小工具（功能里直接用）

local function toast(m)
    gg.toast(tostring(m))
end

local function confirm(m)
    return gg.alert(tostring(m), "确定", "取消") == 1
end

local function ask(label, def, min, max)
    local r = gg.prompt({ label }, { def ~= nil and tostring(def) or "" }, { "number" })
    if r == nil then return nil end
    local n = tonumber(r[1])
    if n == nil then toast("请输入有效数字"); return nil end
    if min ~= nil and n < min then toast("不能小于 " .. min); return nil end
    if max ~= nil and n > max then toast("不能大于 " .. max); return nil end
    return n
end

local function askText(label, def)
    local r = gg.prompt({ label }, { def or "" }, { "text" })
    if r == nil then return nil end
    return r[1] or ""
end

-- 功能写在这里

function 功能1()
    toast("功能1")
end

function 功能2()
    toast("功能2")
end

function 子功能1()
    toast("子功能1")
end

function 子功能2()
    local n = ask("输入一个数字", 1, 0, 100)
    if n then toast("你输入了 " .. n) end
end

function 深层功能()
    toast("三层嵌套")
end

-- 菜单：把函数放进来

ui = {
    功能1,
    功能2,
    { "子菜单",
        子功能1,
        子功能2,
        { "更深一层", 深层功能 },
    },
}

-- 以下为引擎，无需修改

-- 函数 → 名字：扫一遍全局表，函数定义时的名字就是菜单文字
local NAME = {}
for k, v in pairs(_G) do
    if type(k) == "string" and type(v) == "function" and NAME[v] == nil then
        NAME[v] = k
    end
end

local function isSub(item)
    return type(item) == "table" and type(item[1]) == "string"
end

local function label(item, idx)
    if type(item) == "function" then
        return NAME[item] or ("功能 " .. idx)
    elseif isSub(item) then
        return item[1] .. "  >"
    end
    return "功能 " .. idx
end

local function show(list, depth, path)
    while RUNNING do
        local labels = {}
        for i, item in ipairs(list) do
            labels[#labels + 1] = label(item, i)
        end
        if #labels == 0 then labels[1] = "（此菜单还是空的）" end
        labels[#labels + 1] = (depth > 0) and "<- 返回上一级" or "退出脚本"

        local title = TITLE
        if #path > 0 then title = TITLE .. "  ·  " .. table.concat(path, " > ") end

        local c = gg.choice(labels, nil, title)
        if c == nil then return end              -- 返回键：收起菜单，继续常驻

        if c == #labels then
            if depth > 0 then
                return                           -- 回上一层
            elseif confirm("确定退出脚本？") then
                RUNNING = false
            end
        elseif #list == 0 then
            toast("此菜单还没有功能")
        else
            local item = list[c]
            if type(item) == "function" then
                local ok, err = pcall(item)
                if not ok then gg.alert("功能出错：\n" .. tostring(err), "确定") end
            elseif isSub(item) then
                local sub = {}
                for i = 2, #item do sub[#sub + 1] = item[i] end
                local np = {}
                for i = 1, #path do np[i] = path[i] end
                np[#np + 1] = item[1]
                show(sub, depth + 1, np)
            end
        end
    end
end

gg.toast(TITLE .. " 已启动\n点 GG 悬浮图标打开菜单")
while RUNNING do
    if gg.isVisible(true) then
        gg.setVisible(false)
        show(ui, 0, {})
    end
    gg.sleep(150)
end
gg.toast(TITLE .. " 已退出")
""".trimIndent()
}
