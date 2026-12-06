import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { WINDOW_OPTIONS } from '../core/format';
import { WindowChoice, WindowType } from '../core/models';

/** Time window selector (FR3): the five standard windows, or custom dates applied explicitly. */
@Component({
  selector: 'riq-window-picker',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <div class="row">
      <mat-form-field subscriptSizing="dynamic">
        <mat-label>{{ label() }}</mat-label>
        <mat-select [ngModel]="type()" (ngModelChange)="pick($event)">
          @for (option of options; track option.value) {
            <mat-option [value]="option.value">{{ option.label }}</mat-option>
          }
        </mat-select>
      </mat-form-field>
      @if (type() === 'CUSTOM') {
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>From</mat-label>
          <input matInput type="date" [(ngModel)]="from" />
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>To</mat-label>
          <input matInput type="date" [(ngModel)]="to" />
        </mat-form-field>
        <button mat-stroked-button type="button" [disabled]="!from || !to || to < from" (click)="apply()">
          Apply
        </button>
      }
    </div>
  `,
})
export class WindowPicker {
  readonly label = input('Time window');
  readonly initial = input<WindowChoice>({ window: 'LAST_90_DAYS' });
  readonly changed = output<WindowChoice>();

  protected readonly options = WINDOW_OPTIONS;
  protected readonly type = signal<WindowType>('LAST_90_DAYS');
  protected from = '';
  protected to = '';

  ngOnInit(): void {
    const start = this.initial();
    this.type.set(start.window);
    this.from = start.from ?? '';
    this.to = start.to ?? '';
  }

  protected pick(type: WindowType): void {
    this.type.set(type);
    if (type !== 'CUSTOM') {
      this.changed.emit({ window: type });
    }
  }

  protected apply(): void {
    this.changed.emit({ window: 'CUSTOM', from: this.from, to: this.to });
  }
}
