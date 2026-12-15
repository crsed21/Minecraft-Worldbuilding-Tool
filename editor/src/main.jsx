import React from 'react';
import {createRoot} from 'react-dom/client';
import App from './App.jsx';
import '@xyflow/react/dist/style.css';
import './style.css';

/**
 * If the window ever fails to draw, show what happened instead of a blank screen. Work is not lost:
 * every change is already in the recovery copy, which Studio offers to restore after a restart.
 */
class Crash extends React.Component {
  state = {error: null};
  static getDerivedStateFromError(error) { return {error}; }
  componentDidCatch(error, info) { console.error(error, info.componentStack); }
  render() {
    if (!this.state.error) return this.props.children;
    return <div className="crash">
      <h1>Что-то пошло не так</h1>
      <p>Окно редактора столкнулось с ошибкой. Ваши изменения сохранены в резервной копии — после перезапуска Studio предложит их восстановить.</p>
      <pre>{String(this.state.error?.stack || this.state.error).slice(0, 1500)}</pre>
      <button className="primary" onClick={() => location.reload()}>Перезапустить окно</button>
      <p className="muted">Пожалуйста, перешлите текст ошибки разработчику — так её быстрее исправить.</p>
    </div>;
  }
}

createRoot(document.getElementById('root')).render(<Crash><App/></Crash>);
