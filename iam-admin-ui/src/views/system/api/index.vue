<template>
  <div class="app-container">
    <layout-split>
      <template #left>
        <app-options @select="selectApp"/>
      </template>
      <template #right>
        <el-form :model="queryParams" ref="queryRef" :inline="true" @submit.native.prevent label-width="1px;">
          <el-form-item prop="appCode">
            <el-input v-model="queryParams.appCode" disabled style="width: 160px" @keyup.enter.native="handleQuery" />
          </el-form-item>
          <el-form-item prop="module">
            <el-input v-model="queryParams.module" placeholder="模块" clearable style="width: 160px" @keyup.enter.native="handleQuery" />
          </el-form-item>
          <el-form-item prop="apiMethod">
            <el-select v-model="queryParams.apiMethod" placeholder="请求方法" clearable filterable style="width: 120px" @change="handleQuery">
              <el-option v-for="item in API_METHOD" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item prop="apiUri">
            <el-input v-model="queryParams.apiUri" placeholder="URI,模糊搜索" clearable style="width: 160px" @keyup.enter.native="handleQuery" />
          </el-form-item>
          <el-form-item prop="apiName">
            <el-input v-model="queryParams.apiName" placeholder="名称,模糊搜索" clearable style="width: 160px" @keyup.enter.native="handleQuery" />
          </el-form-item>
          <el-form-item prop="menuBindStatus">
            <el-select v-model="queryParams.menuBindStatus" placeholder="绑菜单" clearable filterable style="width: 100px" @change="handleQuery">
              <el-option v-for="item in BOOLEAN" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item prop="writeFlag">
            <el-select v-model="queryParams.writeFlag" placeholder="白名单" clearable filterable style="width: 100px" @change="handleQuery">
              <el-option v-for="item in BOOLEAN" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
            <el-button icon="Refresh" @click="resetQuery">重置</el-button>
          </el-form-item>
          <el-form-item style="float: right;">
            <el-button type="primary" plain icon="Plus" @click="handleAdd" :disabled="!queryParams.appCode">新增</el-button>
            <el-button type="primary" icon="FolderAdd" @click="handleBatchAdd">批量新增</el-button>
          </el-form-item>
        </el-form>
        <el-table v-loading="loading" :data="dataList" @selection-change="handleSelectionChange">
          <el-table-column type="selection" width="55" />
          <el-table-column label="ID" prop="id" width="80" v-if="columns.id.visible"/>
          <el-table-column label="应用编码" prop="appCode" width="120"/>
          <el-table-column label="接口编码" prop="apiCode" width="170"/>
          <el-table-column label="模块" prop="module" width="120"/>
          <el-table-column label="请求方法" prop="apiMethod" width="120">
            <template #default="{row}"><dict-tag :options="API_METHOD" :value="row.apiMethod" /></template>
          </el-table-column>
          <el-table-column label="URI" prop="apiUri" min-width="120" sortable/>
          <el-table-column label="接口名称" prop="apiName" min-width="120" sortable/>
          <el-table-column label="白名单" prop="writeFlag" width="80">
            <template #default="{row}"><dict-tag :options="BOOLEAN" :value="row.writeFlag" /></template>
          </el-table-column>
          <el-table-column label="菜单数" prop="menuBindCount" width="80">
            <template #default="{row}">
              <el-button link type="primary" @click="handleDetail(row)" :disabled="!row.menuBindCount || row.menuBindCount === 0">{{ row.menuBindCount || 0 }}</el-button>
            </template>
          </el-table-column>
          <el-table-column label="备注" prop="remark" min-width="120" v-if="columns.remark.visible"/>
          <el-table-column label="创建时间" prop="createTime" width="160" v-if="columns.createTime.visible">
            <template #default="{row}">{{ parseTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column label="创建人" prop="createBy" width="120" v-if="columns.createBy.visible"/>
          <el-table-column label="更新时间" prop="updateTime" width="160" v-if="columns.updateTime.visible">
            <template #default="{row}">{{ parseTime(row.updateTime) }}</template>
          </el-table-column>
          <el-table-column label="更新人" prop="updateBy" width="120" v-if="columns.updateBy.visible"/>
          <el-table-column fixed="right" width="120">
            <template #header><table-setting v-model:columns="columns"/></template>
            <template #default="{row}">
              <el-button link type="success" icon="View" @click="handleDetail(row)" title="详情"/>
              <el-button link type="primary" icon="Edit" @click="handleUpdate(row)" title="编辑"/>
              <el-popconfirm :title="'确认删除API: '+row.apiUri+'?'" placement="top-end" @confirm="handleDelete(row)">
                <template #reference><el-button link type="danger" icon="Delete" title="删除"/></template>
              </el-popconfirm>
            </template>
          </el-table-column>
        </el-table>

        <div>
          <pagination
            v-show="total > 0"
            :total="total"
            v-model:page="queryParams.current"
            v-model:limit="queryParams.size"
            @pagination="getList"/>
          <div style="position: absolute; margin-top: -32px;">
            <el-button type="primary" plain @click="copySelectedApis" :disabled="selectedRows.length=== 0">
              复制为代码
            </el-button>
            <el-dropdown @command="handleExport" style="margin-left: 12px; vertical-align: middle;">
              <el-button type="warning" plain :loading="exportLoading">
                导出<el-icon class="el-icon--right"><arrow-down /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="all">导出全部（按当前筛选）</el-dropdown-item>
                  <el-dropdown-item command="selected" :disabled="selectedRows.length === 0" divided>
                    导出选中（{{ selectedRows.length }} 条）
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-button type="success" plain icon="Upload" @click="handleImport">导入</el-button>
          </div>
        </div>
      </template>
    </layout-split>

    <edit ref="editRef" @change="getList"/>
    <detail ref="detailRef" />
    <import-api ref="importRef" @change="getList"/>
    <batch-add ref="batchAddRef" @change="getList"/>
  </div>
</template>

<script setup name="IamApi">
import { apiPage, apiRemove, apiExport} from "@/api/system/api";
import Edit from "./components/edit"
import Detail from "./components/detail"
import ImportApi from "./components/import"
import BatchAdd from "./components/batch-add"
import AppOptions from "@/views/components/AppOptions"
import { copy } from "@sh/ui-core/utils/shrimp"
import { ArrowDown } from "@element-plus/icons-vue"


const { proxy } = getCurrentInstance();
const { BOOLEAN, API_METHOD } = proxy.useDict("BOOLEAN", "API_METHOD");
const dataList = ref([]);
const loading = ref(false);
const total = ref(0);
const selectedRows = ref([]);

const columns = ref({
  id: {label: "ID", visible: false},
  sort: {label: "排序", visible: true},
  remark: {label: "备注", visible: true},
  updateBy: {label: "修改人", visible: false},
  updateTime: {label: "修改时间", visible: false},
  createBy: {label: "创建人", visible: false},
  createTime: {label: "创建时间", visible: false},
})

const queryParams = ref({
  current: 1,
  size: 20,
  module: undefined,
  appCode: undefined,
  apiMethod: undefined,
  apiUri: undefined,
  apiName: undefined,
  writeFlag: undefined,
  menuBindStatus: undefined,
  menuCode: undefined,
});

function selectApp(row) {
  queryParams.value.appCode = row.appCode;
  handleQuery();
}

/** 查询参数列表 */
function getList() {
  loading.value = true;
  apiPage(queryParams.value).then(res => {
    const data = res.data;
    dataList.value = data.records;
    total.value = data.total;
  }).finally(() => {
    loading.value = false;
  });
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.value.current = 1;
  getList();
}

/** 重置按钮操作 */
function resetQuery() {
  proxy.resetForm("queryRef");
  handleQuery();
}

function handleAdd() {
  if (!queryParams.value.appCode) {
    return;
  }
  proxy.$refs["editRef"].init({appCode: queryParams.value.appCode});
}
function handleBatchAdd() {
  proxy.$refs["batchAddRef"].init(queryParams.value.appCode);
}
function handleUpdate(row) {
  proxy.$refs["editRef"].init(row);
}

/** 详情按钮操作 */
function handleDetail(row) {
  proxy.$refs["detailRef"].init(row);
}

/** 删除按钮操作 */
function handleDelete(row) {
  apiRemove({id: row.id}).then(res => {
    getList();
    proxy.$modal.msgSuccess("删除成功");
  });
}

/** 处理表格选择变化 */
function handleSelectionChange(selection) {
  selectedRows.value = selection;
}

const exportLoading = ref(false);

/** 导出API：all=按当前筛选全量，selected=仅勾选项；结果 JSON 复制到剪贴板 */
function handleExport(command) {
  const params = command === "selected"
    ? {ids: selectedRows.value.map(row => row.id).join(",")}
    : {...queryParams.value, current: undefined, size: undefined};
  exportLoading.value = true;
  apiExport(params).then(res => {
    const list = res.data || [];
    if (list.length === 0) {
      proxy.$modal.msgWarning("没有可导出的数据");
      return;
    }
    copy(JSON.stringify(list, null, 2), "成功导出 " + list.length + " 条 API（含字段权限）到剪贴板!");
  }).finally(() => {
    exportLoading.value = false;
  });
}

/** 导入按钮操作 */
function handleImport() {
  proxy.$refs["importRef"].init();
}

/** 复制选中的 API 接口代码 */
function copySelectedApis() {
  if (selectedRows.value.length === 0) {
    proxy.$modal.msgWarning("请先选择要复制的 API 接口");
    return;
  }
  let code = '';
  selectedRows.value.forEach((api, index) => {
    const funcName = generateFuncName(api.apiUri);
    const varname = api.apiMethod === 'GET' ? 'params':'data';
    code += `// ${api.apiName}\nexport const ${funcName} = (${varname}) => {\n`;
    code += `  return request({url: '${api.apiUri}', method: '${api.apiMethod.toLowerCase()}', `;
    code += varname;
    code += `})\n}\n\n`;
  });
  copy(code, "成功复制 " + selectedRows.value.length + " 个API 接口代码, 请粘贴到代码文件中!");
}

/** 生成函数名 */
function generateFuncName(uri) {
  if (uri.startsWith('/')) {
    uri = uri.slice(1);
  }
  // 2. 按 '/' 分割路径，并移除第一段
  const parts = uri.split('/').slice(1);
  // 3. 将剩下的部分用 '-' 或 '_' 或其他非字母数字字符连接，再统一处理
  // 先把每一段中的非字母数字字符全部移除
  const cleanedParts = parts.map(part =>
    part.replace(/[^a-zA-Z0-9]/g, '') // 移除所有非字母数字字符
  ).filter(part => part.length > 0);  // 过滤掉空字符串
  // 4. 转为小驼峰命名（camelCase）
  return cleanedParts.map((part, index) => {
    if (index === 0) {
      // 第一部分全转小写
      return part.toLowerCase();
    } else {
      // 后续部分首字母大写，其余小写
      return part.charAt(0).toUpperCase() + part.slice(1).toLowerCase();
    }
  }).join('');
}

</script>
