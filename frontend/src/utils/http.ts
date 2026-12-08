import axios, { AxiosInstance, AxiosResponse } from 'axios';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Session } from '/@/utils/storage';
import type { ApiResponse } from '../types/common';
import qs from 'qs';

// 配置新建一个 axios 实例
const service: AxiosInstance = axios.create({
	baseURL: "",
	timeout: 500000,
	headers: { 'Content-Type': 'application/json' },
	paramsSerializer: {
		serialize(params) {
			return qs.stringify(params, { allowDots: true });
		},
	},
});

// 添加请求拦截器，可以修改请求头中的内容
service.interceptors.request.use(
	(config) => {
		config.headers = config.headers || {}
		// 在请求头中加入唯一请求 ID，方便后端日志追踪\接口幂等控制\排查问题时前后端对齐请求
		config.headers['X-Request-Id'] = `REQ-${Date.now()}-${Math.random().toString(16).slice(2)}`
		if (Session.get('token')) {
			config.headers!['Authorization'] = `${Session.get('token')}`;
		}
		return config;
	},
	(error) => {
		// 对请求错误做些什么
		return Promise.reject(error);
	}
);

// 添加响应拦截器，可以对返回的数据进行加工，返回<T>类型
service.interceptors.response.use(
	<T>(response: AxiosResponse<ApiResponse<T> | T>) => {
		// 对HTTP状态码进行处理
		if (response.status && response.status !== 200) {
			// `token` 过期或者账号已在别处登录
			if (response.code === 401 || response.code === 4001) {
				Session.clear(); // 清除浏览器全部临时缓存
				window.location.href = '/'; // 去登录页
				ElMessageBox.alert('你已被登出，请重新登录', '提示', {})
					.then(() => {})
					.catch(() => {});
			}
			return Promise.reject(service.interceptors.response);
		} else {
			// 对后端状态码进行处理
			const res = response.data;
			// 后端返回的res可能不是ApiResponse格式的，直接返回res
			if (!res || typeof res !== 'object' || !Object.prototype.hasOwnProperty.call(res, 'code')) {
				return res as T;
			}
			const body = res as ApiResponse<T>
			// 此处状态码为整体系统定义的
			if (body.code !== 0) {
				ElMessage.error(body.message || '请求失败')
				return Promise.reject(body)
			}
			return body.data
		}
	},
	(error) => {
		// 对响应错误做点什么
		if (error.message.indexOf('timeout') != -1) {
			ElMessage.error('网络超时');
		} else if (error.message == 'Network Error') {
			ElMessage.error('网络连接错误');
		} else {
			if (error.response.data) ElMessage.error(error.response.statusText);
			else ElMessage.error('接口路径找不到');
		}
		return Promise.reject(error);
	}
);

// 导出 axios 实例
export default service;
